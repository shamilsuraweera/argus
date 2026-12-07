package lk.argus.api.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lk.argus.api.audit.AuditChain;
import lk.argus.api.auth.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AuditRepository {

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** What a stored copilot record contained, as fingerprints, so the audit log can vouch for it. */
    public record Stored(UUID id, String question, String answer) {}

    public Stored recordCopilot(String conversationId, UUID caseId, String question, String answer, String toolCallsJson,
                              String model, long inputTokens, long outputTokens, String outcome) {
        UUID id = UUID.randomUUID();
        String storedQuestion = question.length() > 4000 ? question.substring(0, 4000) : question;
        jdbc.sql("""
                INSERT INTO copilot_audit (id, conversation_id, case_id, question, answer, tool_calls, model,
                                           input_tokens, output_tokens, outcome, username)
                VALUES (:id, :conv, :case, :q, :a, :tools, :model, :in, :out, :outcome, :user)""")
                .param("id", Ids.toBytes(id))
                .param("conv", conversationId)
                .param("case", caseId == null ? null : Ids.toBytes(caseId))
                .param("q", storedQuestion)
                .param("a", answer)
                .param("tools", toolCallsJson)
                .param("model", model)
                .param("in", inputTokens)
                .param("out", outputTokens)
                .param("outcome", outcome)
                .param("user", CurrentUser.username())
                .update();
        return new Stored(id, AuditChain.sha256(storedQuestion), AuditChain.sha256(answer));
    }

    /** Fingerprints of a stored record as it is now, or empty if it is gone. */
    public Optional<Stored> fingerprint(UUID id) {
        return jdbc.sql("SELECT question, answer FROM copilot_audit WHERE id = :id").param("id", Ids.toBytes(id))
                .query((rs, i) -> new Stored(id, AuditChain.sha256(rs.getString(1)), AuditChain.sha256(rs.getString(2) == null ? "" : rs.getString(2))))
                .optional();
    }

    public List<UUID> allIds() {
        return jdbc.sql("SELECT id FROM copilot_audit").query((rs, i) -> Ids.fromBytes(rs.getBytes(1))).list();
    }
}
