package lk.argus.api.copilot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.copilot.ModelSession.ToolCall;
import lk.argus.api.copilot.ModelSession.ToolResult;
import lk.argus.api.copilot.ModelSession.ToolSpec;
import lk.argus.api.copilot.ModelSession.Turn;
import lk.argus.api.persistence.AuditRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CopilotServiceTest {

    /** A scripted model: returns the queued turns in order and remembers what it was sent. */
    static class FakeSession implements ModelSession {
        final List<Turn> script;
        final List<String> userMessages = new ArrayList<>();
        final List<List<ToolResult>> toolResults = new ArrayList<>();

        FakeSession(List<Turn> script) { this.script = new ArrayList<>(script); }

        public Turn send(String m) { userMessages.add(m); return script.remove(0); }
        public Turn sendToolResults(List<ToolResult> r) { toolResults.add(r); return script.remove(0); }
    }

    private static Turn text(String t) { return new Turn(t, List.of(), false, 10, 5); }
    private static Turn calls(ToolCall... c) { return new Turn("", List.of(c), false, 20, 8); }

    private final CopilotTools tools = mock(CopilotTools.class);
    private final AuditRepository audit = mock(AuditRepository.class);
    private final CopilotProperties props = new CopilotProperties("claude-opus-5-5", "medium", 3, 16000, 60);

    private CopilotService service(FakeSession session) {
        ModelGateway gateway = new ModelGateway() {
            public ModelSession open(String system, List<ToolSpec> specs) { return session; }
            public String modelName() { return "claude-opus-5-5"; }
        };
        return new CopilotService(gateway, tools, props, audit, mock(lk.argus.api.audit.AuditLog.class), JsonMapper.builder().build());
    }

    @Test
    void answersDirectlyWhenNoToolIsNeeded() {
        var session = new FakeSession(List.of(text("Hello analyst.")));
        var reply = service(session).chat(null, "hi", null);

        assertEquals("Hello analyst.", reply.answer());
        assertEquals("ANSWERED", reply.outcome());
        assertTrue(reply.toolCalls().isEmpty());
        assertFalse(reply.conversationId().isBlank());
        verify(audit).recordCopilot(eq(reply.conversationId()), any(), eq("hi"), eq("Hello analyst."), any(),
                eq("claude-opus-5-5"), eq(10L), eq(5L), eq("ANSWERED"));
    }

    @Test
    void runsRequestedToolsAndFeedsResultsBack() {
        when(tools.run("get_ring", Map.of("account_id", "ACC-1"))).thenReturn("{\"size\":4}");
        var session = new FakeSession(List.of(
                calls(new ToolCall("t1", "get_ring", Map.of("account_id", "ACC-1"))),
                text("ACC-1 is in a ring of 4 [ring ring-ACC-1].")));
        var reply = service(session).chat(null, "is ACC-1 in a ring?", null);

        assertEquals("ACC-1 is in a ring of 4 [ring ring-ACC-1].", reply.answer());
        assertEquals(1, reply.toolCalls().size());
        assertEquals("get_ring", reply.toolCalls().get(0).name());
        assertFalse(reply.toolCalls().get(0).error());
        assertEquals(List.of(new ToolResult("t1", "{\"size\":4}", false)), session.toolResults.get(0));
        assertEquals(30, reply.inputTokens());   // 20 + 10 across both model turns
        assertEquals(13, reply.outputTokens());
    }

    @Test
    void reportsBadToolInputToTheModelAsAnError() {
        when(tools.run(eq("get_case"), any())).thenThrow(new IllegalArgumentException("no case with id x"));
        var session = new FakeSession(List.of(
                calls(new ToolCall("t1", "get_case", Map.of("case_id", "x"))),
                text("I could not find that case.")));
        var reply = service(session).chat(null, "show case x", null);

        assertTrue(reply.toolCalls().get(0).error());
        assertEquals(new ToolResult("t1", "Error: no case with id x", true), session.toolResults.get(0).get(0));
        assertEquals("I could not find that case.", reply.answer());
    }

    @Test
    void stopsWhenModelKeepsCallingToolsPastTheLimit() {
        when(tools.run(any(), any())).thenReturn("{}");
        ToolCall c = new ToolCall("t", "list_cases", Map.of());
        var session = new FakeSession(List.of(calls(c), calls(c), calls(c), calls(c), calls(c)));
        var reply = service(session).chat(null, "loop forever", null);

        assertEquals("TRUNCATED", reply.outcome());
        assertEquals(3, reply.toolCalls().size()); // maxToolRounds = 3
    }

    @Test
    void refusalIsReportedNotHidden() {
        var session = new FakeSession(List.of(new Turn("", List.of(), true, 5, 0)));
        var reply = service(session).chat(null, "something disallowed", null);
        assertEquals("REFUSED", reply.outcome());
    }

    @Test
    void sameConversationIdReusesTheSessionAndCaseContextIsPassedAlong() {
        var session = new FakeSession(List.of(text("one"), text("two")));
        var svc = service(session);
        UUID caseId = UUID.randomUUID();
        var first = svc.chat("conv-1", "first question", caseId);
        var second = svc.chat("conv-1", "follow-up", null);

        assertEquals("conv-1", second.conversationId());
        assertEquals("[The analyst is viewing case %s]\nfirst question".formatted(caseId), session.userMessages.get(0));
        assertEquals("follow-up", session.userMessages.get(1));
        assertEquals("one", first.answer());
    }

    @Test
    void modelUnavailableIsAuditedAndRethrown() {
        ModelSession failing = new ModelSession() {
            public Turn send(String m) { throw new CopilotUnavailableException(503, "no credentials", null); }
            public Turn sendToolResults(List<ToolResult> r) { throw new IllegalStateException(); }
        };
        ModelGateway gateway = new ModelGateway() {
            public ModelSession open(String s, List<ToolSpec> t) { return failing; }
            public String modelName() { return "m"; }
        };
        var svc = new CopilotService(gateway, tools, props, audit, mock(lk.argus.api.audit.AuditLog.class), JsonMapper.builder().build());

        var e = assertThrows(CopilotUnavailableException.class, () -> svc.chat(null, "q", null));
        assertEquals(503, e.status());
        verify(audit).recordCopilot(any(), any(), eq("q"), eq("no credentials"), any(), any(), eq(0L), eq(0L), eq("ERROR"));
    }

    @Test
    void blankMessageIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service(new FakeSession(List.of())).chat(null, "  ", null));
    }
}
