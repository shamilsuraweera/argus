package lk.argus.api.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CaseRepository {

    public record CaseView(UUID id, String title, String status, String resolution, String assignee, String accountId,
                           Instant openedAt, Instant closedAt, int alertCount, int maxScore) {}

    public static final List<String> RESOLUTIONS = List.of("CONFIRMED_FRAUD", "FALSE_POSITIVE");

    public static final List<String> STATUSES = List.of("OPEN", "INVESTIGATING", "ESCALATED", "CLOSED");

    private static final String SELECT = """
            SELECT c.id, c.title, c.status, c.resolution, c.assignee, c.account_id, c.opened_at, c.closed_at,
                   COUNT(a.id) AS alert_count, NVL(MAX(a.score), 0) AS max_score
            FROM fraud_cases c LEFT JOIN alerts a ON a.case_id = c.id""";
    private static final String GROUP = " GROUP BY c.id, c.title, c.status, c.resolution, c.assignee, c.account_id, c.opened_at, c.closed_at";

    private final JdbcClient jdbc;

    public CaseRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The account's open (not closed) case, if any. Call after locking the account row. */
    public Optional<UUID> findActiveCase(String accountId) {
        return jdbc.sql("SELECT id FROM fraud_cases WHERE account_id = :a AND status <> 'CLOSED' FETCH FIRST 1 ROWS ONLY")
                .param("a", accountId).query((rs, i) -> Ids.fromBytes(rs.getBytes("id"))).optional();
    }

    public UUID open(String accountId) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO fraud_cases (id, title, account_id) VALUES (:id, :title, :a)")
                .param("id", Ids.toBytes(id))
                .param("title", "Suspicious activity on " + accountId)
                .param("a", accountId)
                .update();
        return id;
    }

    public List<CaseView> list(String status, int limit) {
        String where = status == null ? "" : " WHERE c.status = :status";
        var spec = jdbc.sql(SELECT + where + GROUP + " ORDER BY max_score DESC, c.opened_at DESC FETCH FIRST :limit ROWS ONLY")
                .param("limit", limit);
        if (status != null) spec = spec.param("status", status);
        return spec.query(this::map).list();
    }

    public Optional<CaseView> find(UUID id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id" + GROUP)
                .param("id", Ids.toBytes(id)).query(this::map).optional();
    }

    /** Resolution is only kept for closed cases; reopening a case clears it. */
    public boolean updateStatus(UUID id, String status, String resolution) {
        boolean closed = "CLOSED".equals(status);
        return jdbc.sql("""
                UPDATE fraud_cases
                SET status = :status,
                    resolution = :resolution,
                    closed_at = CASE WHEN :closed = 1 THEN SYSTIMESTAMP ELSE NULL END
                WHERE id = :id""")
                .param("status", status).param("resolution", closed ? resolution : null)
                .param("closed", closed ? 1 : 0).param("id", Ids.toBytes(id)).update() > 0;
    }

    /** New evidence arrived: the case summary and its embedding need rebuilding. */
    public void markStale(UUID id) {
        jdbc.sql("UPDATE fraud_cases SET summary_stale = 1 WHERE id = :id").param("id", Ids.toBytes(id)).update();
    }

    private CaseView map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        OffsetDateTime closed = rs.getObject("closed_at", OffsetDateTime.class);
        return new CaseView(
                Ids.fromBytes(rs.getBytes("id")), rs.getString("title"), rs.getString("status"),
                rs.getString("resolution"), rs.getString("assignee"), rs.getString("account_id"),
                rs.getObject("opened_at", OffsetDateTime.class).toInstant(),
                closed == null ? null : closed.toInstant(),
                rs.getInt("alert_count"), rs.getInt("max_score"));
    }
}
