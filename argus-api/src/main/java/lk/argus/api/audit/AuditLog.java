package lk.argus.api.audit;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.auth.CurrentUser;
import lk.argus.api.persistence.Ids;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * Appends to the audit log. Each entry is chained to the one before it, so removing or changing any of them breaks
 * the chain. Recording joins the caller's transaction: if the action is rolled back, so is its audit entry, and if
 * the entry cannot be written, the action does not happen.
 */
@Service
public class AuditLog {

    private static final Logger log = LoggerFactory.getLogger(AuditLog.class);
    static final int MAX_DETAIL = 2000;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final byte[] key;

    public AuditLog(JdbcClient jdbc, JsonMapper json, AuditProperties props) {
        this.jdbc = jdbc;
        this.json = json;
        this.key = props.key() == null || props.key().isBlank() ? null : props.key().getBytes(StandardCharsets.UTF_8);
        if (key == null) {
            log.warn("ARGUS_AUDIT_KEY is not set: the audit chain uses plain SHA-256, so someone with write access to the database "
                    + "could rebuild it. Set a secret key (kept outside the database) to make forgery detectable.");
        }
    }

    byte[] key() { return key; }

    public boolean keyed() { return key != null; }

    /** Records an action by the signed-in user. */
    public AuditEntry record(String action, String targetType, String targetId, Map<String, ?> detail) {
        return record(CurrentUser.username(), action, targetType, targetId, detail);
    }

    /** Records an action by a named actor, for events with no signed-in user, such as a failed sign-in. */
    @Transactional
    public AuditEntry record(String actor, String action, String targetType, String targetId, Map<String, ?> detail) {
        String detailJson = detail == null || detail.isEmpty() ? null : json.writeValueAsString(detail);
        if (detailJson != null && detailJson.length() > MAX_DETAIL) throw new IllegalArgumentException("audit detail is too long");
        actor = cut(actor, 100);
        targetId = cut(targetId, 64);

        // The head row serialises writers so two entries can never claim the same place in the chain.
        var head = jdbc.sql("SELECT last_seq, last_mac FROM audit_head WHERE id = 1 FOR UPDATE")
                .query((rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)}).optional()
                .orElseThrow(() -> new IllegalStateException("audit_head is missing"));
        long seq = (Long) head[0] + 1;
        String prev = (String) head[1];
        Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String remote = cut(remoteAddress(), 64);
        String mac = AuditChain.mac(key, AuditChain.canonical(prev, seq, at, actor, action, targetType, targetId, detailJson, remote));

        jdbc.sql("""
                INSERT INTO audit_log (seq, occurred_at, actor, action, target_type, target_id, detail, remote_addr, prev_mac, entry_mac, mac_alg)
                VALUES (:seq, :at, :actor, :action, :tt, :tid, :detail, :ip, :prev, :mac, :alg)""")
                .param("seq", seq).param("at", LocalDateTime.ofInstant(at, ZoneOffset.UTC)).param("actor", actor).param("action", action)
                .param("tt", targetType).param("tid", targetId).param("detail", detailJson).param("ip", remote)
                .param("prev", prev).param("mac", mac).param("alg", AuditChain.algorithm(key)).update();
        jdbc.sql("UPDATE audit_head SET last_seq = :seq, last_mac = :mac WHERE id = 1").param("seq", seq).param("mac", mac).update();
        return new AuditEntry(null, seq, at, actor, action, targetType, targetId, detailJson, remote, prev, mac, AuditChain.algorithm(key));
    }

    /** Newest first. {@code before} pages backwards: pass the lowest seq of the previous page. */
    public List<AuditEntry> list(int limit, String action, String actor, Long before) {
        StringBuilder sql = new StringBuilder(SELECT + " WHERE 1 = 1");
        var q = new ArrayList<Object[]>();
        if (action != null && !action.isBlank()) { sql.append(" AND action = :action"); q.add(new Object[]{"action", action.toUpperCase()}); }
        if (actor != null && !actor.isBlank()) { sql.append(" AND LOWER(actor) = :actor"); q.add(new Object[]{"actor", actor.trim().toLowerCase()}); }
        if (before != null) { sql.append(" AND seq < :before"); q.add(new Object[]{"before", before}); }
        sql.append(" ORDER BY seq DESC FETCH FIRST :n ROWS ONLY");
        var stmt = jdbc.sql(sql.toString()).param("n", limit);
        for (Object[] p : q) stmt = stmt.param((String) p[0], p[1]);
        return stmt.query(AuditLog::map).list();
    }

    public List<AuditEntry> forTarget(String targetType, String targetId) {
        return jdbc.sql(SELECT + " WHERE target_type = :tt AND target_id = :tid ORDER BY seq")
                .param("tt", targetType).param("tid", targetId).query(AuditLog::map).list();
    }

    /** The newest entry, or null if the log is empty. */
    public AuditEntry latest() {
        return jdbc.sql(SELECT + " ORDER BY seq DESC FETCH FIRST 1 ROW ONLY").query(AuditLog::map).optional().orElse(null);
    }

    /** True if the entry's own hash is what it should be. */
    public boolean checkMac(AuditEntry e) {
        if (needsMissingKey(e)) return false;
        byte[] k = AuditChain.HMAC.equals(e.macAlg()) ? key : null;
        return e.entryMac().equals(AuditChain.mac(k, AuditChain.canonical(e.prevMac(), e.seq(), e.occurredAt(), e.actor(), e.action(),
                e.targetType(), e.targetId(), e.detail(), e.remoteAddr())));
    }

    boolean needsMissingKey(AuditEntry e) { return AuditChain.HMAC.equals(e.macAlg()) && key == null; }

    static final String SELECT = """
            SELECT id, seq, occurred_at, actor, action, target_type, target_id, detail, remote_addr, prev_mac, entry_mac, mac_alg
            FROM audit_log""";

    static AuditEntry map(ResultSet rs, int row) throws SQLException {
        return new AuditEntry(Ids.fromBytes(rs.getBytes("id")), rs.getLong("seq"),
                rs.getObject("occurred_at", LocalDateTime.class).toInstant(ZoneOffset.UTC), rs.getString("actor"), rs.getString("action"),
                rs.getString("target_type"), rs.getString("target_id"), rs.getString("detail"), rs.getString("remote_addr"),
                rs.getString("prev_mac"), rs.getString("entry_mac"), rs.getString("mac_alg"));
    }

    private static String remoteAddress() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
                ? ((HttpServletRequest) a.getRequest()).getRemoteAddr() : null;
    }

    private static String cut(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }
}
