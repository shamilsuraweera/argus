package lk.argus.api.sar;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lk.argus.api.persistence.Ids;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class SarRepository {

    /** Totals over the transactions behind a case's alerts. */
    public record TxTotals(int count, Map<String, BigDecimal> byCurrency, Instant first, Instant last) {}

    private static final String SELECT = """
            SELECT id, case_id, version, status, JSON_SERIALIZE(facts) AS facts, JSON_SERIALIZE(content) AS content,
                   JSON_SERIALIZE(original_content) AS original_content, model, input_tokens, output_tokens,
                   created_at, updated_at, approved_at, approved_by
            FROM sar_drafts""";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public SarRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    // ---- evidence ----------------------------------------------------------------------------

    public TxTotals totals(UUID caseId) {
        Map<String, BigDecimal> byCurrency = new LinkedHashMap<>();
        int[] count = {0};
        Instant[] range = {null, null};
        jdbc.sql("""
                SELECT t.currency, COUNT(*) AS n, SUM(t.amount) AS total, MIN(t.occurred_at) AS first_at, MAX(t.occurred_at) AS last_at
                FROM (SELECT DISTINCT transaction_id FROM alerts WHERE case_id = :id) a
                JOIN transactions t ON t.id = a.transaction_id GROUP BY t.currency ORDER BY total DESC""")
                .param("id", Ids.toBytes(caseId))
                .query((rs, i) -> {
                    byCurrency.put(rs.getString("currency"), rs.getBigDecimal("total"));
                    count[0] += rs.getInt("n");
                    Instant f = rs.getObject("first_at", OffsetDateTime.class).toInstant();
                    Instant l = rs.getObject("last_at", OffsetDateTime.class).toInstant();
                    if (range[0] == null || f.isBefore(range[0])) range[0] = f;
                    if (range[1] == null || l.isAfter(range[1])) range[1] = l;
                    return null;
                }).list();
        return new TxTotals(count[0], byCurrency, range[0], range[1]);
    }

    /** The largest transactions behind the case's alerts, oldest first. */
    public List<SarFacts.TxLine> topTransactions(UUID caseId, int limit) {
        List<SarFacts.TxLine> rows = new ArrayList<>(jdbc.sql("""
                SELECT t.id, t.occurred_at, t.amount, t.currency, t.country, t.counterparty_id, t.device_id, MAX(a.score) AS score
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id
                WHERE a.case_id = :id
                GROUP BY t.id, t.occurred_at, t.amount, t.currency, t.country, t.counterparty_id, t.device_id
                ORDER BY t.amount DESC FETCH FIRST :n ROWS ONLY""")
                .param("id", Ids.toBytes(caseId)).param("n", limit)
                .query((rs, i) -> new SarFacts.TxLine(Ids.fromBytes(rs.getBytes("id")),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant(), rs.getBigDecimal("amount"),
                        rs.getString("currency"), rs.getString("country"), rs.getString("counterparty_id"),
                        rs.getString("device_id"), rs.getInt("score"))).list());
        rows.sort(java.util.Comparator.comparing(SarFacts.TxLine::at));
        return rows;
    }

    // ---- drafts ------------------------------------------------------------------------------

    /** Stores a new version for the case. The case row is locked so concurrent requests get distinct versions. */
    @Transactional
    public SarDraft create(UUID caseId, SarFacts facts, SarContent content, String model, long in, long out) {
        jdbc.sql("SELECT id FROM fraud_cases WHERE id = :id FOR UPDATE").param("id", Ids.toBytes(caseId)).query().singleValue();
        int version = jdbc.sql("SELECT NVL(MAX(version), 0) + 1 FROM sar_drafts WHERE case_id = :id")
                .param("id", Ids.toBytes(caseId)).query(Integer.class).single();
        UUID id = UUID.randomUUID();
        String contentJson = json.writeValueAsString(content);
        jdbc.sql("""
                INSERT INTO sar_drafts (id, case_id, version, facts, content, original_content, model, input_tokens, output_tokens)
                VALUES (:id, :case, :v, :facts, :content, :content, :model, :in, :out)""")
                .param("id", Ids.toBytes(id)).param("case", Ids.toBytes(caseId)).param("v", version)
                .param("facts", json.writeValueAsString(facts)).param("content", contentJson)
                .param("model", model).param("in", in).param("out", out).update();
        return find(id).orElseThrow();
    }

    public Optional<SarDraft> find(UUID id) {
        return jdbc.sql(SELECT + " WHERE id = :id").param("id", Ids.toBytes(id)).query(this::map).optional();
    }

    public List<SarDraft> forCase(UUID caseId) {
        return jdbc.sql(SELECT + " WHERE case_id = :id ORDER BY version DESC")
                .param("id", Ids.toBytes(caseId)).query(this::map).list();
    }

    /** Every approved report: the ones whose text must never change. */
    public List<SarDraft> approved() {
        return jdbc.sql(SELECT + " WHERE status = 'APPROVED' ORDER BY approved_at").query(this::map).list();
    }

    /** Returns false if the draft is missing or already approved. */
    public boolean updateContent(UUID id, SarContent content) {
        return jdbc.sql("UPDATE sar_drafts SET content = :c, updated_at = SYSTIMESTAMP WHERE id = :id AND status = 'DRAFT'")
                .param("c", json.writeValueAsString(content)).param("id", Ids.toBytes(id)).update() > 0;
    }

    public boolean approve(UUID id, String reviewer) {
        return jdbc.sql("""
                UPDATE sar_drafts SET status = 'APPROVED', approved_by = :who, approved_at = SYSTIMESTAMP, updated_at = SYSTIMESTAMP
                WHERE id = :id AND status = 'DRAFT'""")
                .param("who", reviewer).param("id", Ids.toBytes(id)).update() > 0;
    }

    private SarDraft map(ResultSet rs, int row) throws SQLException {
        SarContent content = json.readValue(rs.getString("content"), SarContent.class);
        SarContent original = json.readValue(rs.getString("original_content"), SarContent.class);
        OffsetDateTime approved = rs.getObject("approved_at", OffsetDateTime.class);
        return new SarDraft(Ids.fromBytes(rs.getBytes("id")), Ids.fromBytes(rs.getBytes("case_id")), rs.getInt("version"),
                rs.getString("status"), json.readValue(rs.getString("facts"), SarFacts.class), content, original,
                !content.equals(original), rs.getString("model"), rs.getLong("input_tokens"), rs.getLong("output_tokens"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant(),
                approved == null ? null : approved.toInstant(), rs.getString("approved_by"));
    }
}
