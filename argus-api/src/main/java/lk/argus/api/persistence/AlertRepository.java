package lk.argus.api.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AlertRepository {

    public record AlertView(UUID id, UUID transactionId, String accountId, int score,
                            JsonNode reasons, UUID caseId, Instant createdAt) {}

    private static final String SELECT = """
            SELECT a.id, a.transaction_id, t.account_id, a.score, JSON_SERIALIZE(a.reasons) AS reasons,
                   a.case_id, a.created_at
            FROM alerts a JOIN transactions t ON t.id = a.transaction_id""";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public AlertRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void save(UUID id, UUID transactionId, int score, String reasonsJson, UUID caseId) {
        jdbc.sql("INSERT INTO alerts (id, transaction_id, score, reasons, case_id) VALUES (:id, :tx, :score, :reasons, :case)")
                .param("id", Ids.toBytes(id))
                .param("tx", Ids.toBytes(transactionId))
                .param("score", score)
                .param("reasons", reasonsJson)
                .param("case", caseId == null ? null : Ids.toBytes(caseId))
                .update();
    }

    public List<AlertView> recent(int limit) {
        return jdbc.sql(SELECT + " ORDER BY a.created_at DESC FETCH FIRST :limit ROWS ONLY")
                .param("limit", limit).query(this::map).list();
    }

    public List<AlertView> forCase(UUID caseId) {
        return jdbc.sql(SELECT + " WHERE a.case_id = :case ORDER BY a.created_at DESC")
                .param("case", Ids.toBytes(caseId)).query(this::map).list();
    }

    private AlertView map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new AlertView(
                Ids.fromBytes(rs.getBytes("id")),
                Ids.fromBytes(rs.getBytes("transaction_id")),
                rs.getString("account_id"),
                rs.getInt("score"),
                json.readTree(rs.getString("reasons")),
                Ids.fromBytes(rs.getBytes("case_id")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
