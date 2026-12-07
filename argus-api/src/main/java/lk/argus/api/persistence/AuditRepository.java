package lk.argus.api.persistence;

import java.util.UUID;
import lk.argus.api.auth.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AuditRepository {

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void recordCopilot(String conversationId, UUID caseId, String question, String answer, String toolCallsJson,
                              String model, long inputTokens, long outputTokens, String outcome) {
        jdbc.sql("""
                INSERT INTO copilot_audit (conversation_id, case_id, question, answer, tool_calls, model,
                                           input_tokens, output_tokens, outcome, username)
                VALUES (:conv, :case, :q, :a, :tools, :model, :in, :out, :outcome, :user)""")
                .param("conv", conversationId)
                .param("case", caseId == null ? null : Ids.toBytes(caseId))
                .param("q", question.length() > 4000 ? question.substring(0, 4000) : question)
                .param("a", answer)
                .param("tools", toolCallsJson)
                .param("model", model)
                .param("in", inputTokens)
                .param("out", outputTokens)
                .param("outcome", outcome)
                .param("user", CurrentUser.username())
                .update();
    }
}
