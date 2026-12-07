package lk.argus.api.copilot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.copilot.ModelSession.ToolCall;
import lk.argus.api.copilot.ModelSession.ToolResult;
import lk.argus.api.copilot.ModelSession.Turn;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.persistence.AuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Runs the investigator copilot: asks the model, runs the tools it requests, and records everything. */
@Service
public class CopilotService {

    private static final Logger log = LoggerFactory.getLogger(CopilotService.class);
    private static final int MAX_CONVERSATIONS = 200;

    static final String SYSTEM_PROMPT = """
            You are Argus Copilot, an assistant for fraud investigators at a bank. You help an analyst understand \
            why a case was flagged, how it connects to other accounts, whether similar cases have happened before, \
            and what internal policy says.

            Work from evidence only. Use the tools to look things up, and base every statement about a case, \
            account, ring or policy on what the tools returned. If the tools do not show something, say that you \
            could not find it. Never invent ids, amounts, scores or policy wording.

            Cite your sources inline in square brackets: [case <id>], [account <id>], [ring <id>], \
            [policy <title>]. For a past case also give its outcome when known.

            You advise, the analyst decides. Say what the evidence suggests and how strong it is, and recommend \
            next steps, but do not declare that someone committed fraud. When policy requires an action, quote or \
            closely paraphrase the policy passage you found.

            Keep answers short and scannable: lead with the answer, then the supporting evidence. Ask one brief \
            question only if you cannot proceed without it. If a question is unrelated to fraud investigation, \
            say that you can only help with Argus cases and policies.""";

    public record ToolCallLog(String name, Map<String, Object> input, boolean error) {}

    public record Reply(String conversationId, String answer, List<ToolCallLog> toolCalls, String model,
                        long inputTokens, long outputTokens, String outcome) {}

    private final ModelGateway gateway;
    private final CopilotTools tools;
    private final CopilotProperties props;
    private final AuditRepository audit;
    private final AuditLog auditLog;
    private final JsonMapper json;

    private final Map<String, Conversation> conversations = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Conversation> eldest) {
            return size() > MAX_CONVERSATIONS;
        }
    };

    private static final class Conversation {
        final ModelSession session;
        Conversation(ModelSession session) { this.session = session; }
    }

    public CopilotService(ModelGateway gateway, CopilotTools tools, CopilotProperties props,
                          AuditRepository audit, AuditLog auditLog, JsonMapper json) {
        this.gateway = gateway;
        this.tools = tools;
        this.props = props;
        this.audit = audit;
        this.auditLog = auditLog;
        this.json = json;
    }

    public Reply chat(String conversationId, String message, UUID caseId) {
        if (message == null || message.isBlank()) throw new IllegalArgumentException("message is required");
        String id = conversationId == null || conversationId.isBlank() ? UUID.randomUUID().toString() : conversationId;
        Conversation conv = conversation(id);

        String prompt = caseId == null ? message : "[The analyst is viewing case %s]\n%s".formatted(caseId, message);
        List<ToolCallLog> log = new ArrayList<>();
        long in = 0, out = 0;
        String answer;
        String outcome = "ANSWERED";

        // One turn at a time per conversation: the session holds the running message history.
        synchronized (conv) {
            try {
                Turn turn = conv.session.send(prompt);
                int rounds = 0;
                while (true) {
                    in += turn.inputTokens();
                    out += turn.outputTokens();
                    if (turn.refused()) {
                        outcome = "REFUSED";
                        answer = "The model declined to answer this request.";
                        break;
                    }
                    if (turn.toolCalls().isEmpty()) {
                        answer = turn.text();
                        break;
                    }
                    if (++rounds > props.maxToolRounds()) {
                        outcome = "TRUNCATED";
                        answer = "I could not finish within the tool limit. Try a narrower question, for example "
                                + "about one case or account.";
                        break;
                    }
                    List<ToolResult> results = new ArrayList<>();
                    for (ToolCall call : turn.toolCalls()) results.add(runTool(call, log));
                    turn = conv.session.sendToolResults(results);
                }
            } catch (CopilotUnavailableException e) {
                record(id, caseId, message, e.getMessage(), log, in, out, "ERROR");
                throw e;
            }
        }
        record(id, caseId, message, answer, log, in, out, outcome);
        return new Reply(id, answer, log, gateway.modelName(), in, out, outcome);
    }

    private ToolResult runTool(ToolCall call, List<ToolCallLog> trail) {
        try {
            String result = tools.run(call.name(), call.input());
            trail.add(new ToolCallLog(call.name(), call.input(), false));
            return new ToolResult(call.id(), result, false);
        } catch (IllegalArgumentException e) {
            trail.add(new ToolCallLog(call.name(), call.input(), true));
            return new ToolResult(call.id(), "Error: " + e.getMessage(), true);
        } catch (RuntimeException e) {
            log.warn("Copilot tool {} failed", call.name(), e);
            trail.add(new ToolCallLog(call.name(), call.input(), true));
            return new ToolResult(call.id(), "Error: the tool failed unexpectedly", true);
        }
    }

    private Conversation conversation(String id) {
        synchronized (conversations) {
            Conversation c = conversations.get(id);
            if (c == null) {
                c = new Conversation(gateway.open(SYSTEM_PROMPT, tools.specs()));
                conversations.put(id, c);
            }
            return c;
        }
    }

    private void record(String id, UUID caseId, String question, String answer, List<ToolCallLog> calls,
                        long in, long out, String outcome) {
        try {
            var stored = audit.recordCopilot(id, caseId, question, answer, json.writeValueAsString(calls),
                    gateway.modelName(), in, out, outcome);
            if (stored != null) { // the tamper-evident log vouches for what was asked and answered
                var detail = new LinkedHashMap<String, Object>();
                detail.put("copilotAuditId", stored.id().toString());
                detail.put("conversationId", id);
                if (caseId != null) detail.put("caseId", caseId.toString());
                detail.put("questionSha256", stored.question());
                detail.put("answerSha256", stored.answer());
                detail.put("tools", calls.stream().map(ToolCallLog::name).toList());
                detail.put("outcome", outcome);
                auditLog.record("COPILOT_QUESTION", caseId == null ? null : "CASE", caseId == null ? null : caseId.toString(), detail);
            }
        } catch (RuntimeException e) {
            // never lose the answer over audit, but make the gap loud
            log.error("Could not write the copilot audit record: {}", e.getMessage(), e);
        }
    }
}
