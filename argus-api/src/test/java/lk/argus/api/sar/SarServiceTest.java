package lk.argus.api.sar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lk.argus.api.copilot.CopilotUnavailableException;
import lk.argus.api.copilot.ModelGateway;
import lk.argus.api.copilot.ModelSession;
import lk.argus.api.web.ApiException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SarServiceTest {

    private final SarEvidence evidence = mock(SarEvidence.class);
    private final SarRepository repo = mock(SarRepository.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final UUID caseId = UUID.randomUUID();

    private static final String GOOD = """
            {"subject":"Account ACC-1 shows suspected mule activity.","narrative":"Between 1 and 2 Dec the account sent three transfers.",
             "suspiciousIndicators":["Shared device DEV-X"],"recommendedActions":["Hold outgoing transfers"],
             "policyReferences":["Money Mule Policy: group review"],"dataGaps":["Customer identity not in evidence"]}""";

    private SarFacts facts() {
        return new SarFacts(caseId, "Suspicious activity on ACC-1", "ACC-1", "OPEN", 3, 100, 3,
                Map.of("USD", new BigDecimal("30000")), Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-02T00:00:00Z"),
                Map.of("HIGH_AMOUNT", 3), Map.of("KP", 3), null, List.of(), List.of(), List.of());
    }

    private final lk.argus.api.audit.AuditLog audit = mock(lk.argus.api.audit.AuditLog.class);

    private SarService service(ModelGateway.Generated generated) {
        ModelGateway gateway = new ModelGateway() {
            public ModelSession open(String s, List<ModelSession.ToolSpec> t) { throw new UnsupportedOperationException(); }
            public ModelGateway.Generated generateJson(String system, String user, Map<String, Object> schema) {
                assertTrue(user.contains("Evidence package"), "evidence must be sent to the model");
                assertTrue(user.contains("ACC-1"));
                assertEquals(SarContent.SCHEMA, schema);
                return generated;
            }
            public String modelName() { return "claude-opus-5-5"; }
        };
        when(evidence.gather(caseId)).thenReturn(facts());
        return new SarService(evidence, gateway, repo, json, audit);
    }

    @Test
    void storesTheModelsSectionsAsANewDraft() {
        var svc = service(new ModelGateway.Generated(GOOD, 4000, 900, false));
        var content = new SarContent("Account ACC-1 shows suspected mule activity.", "Between 1 and 2 Dec the account sent three transfers.",
                List.of("Shared device DEV-X"), List.of("Hold outgoing transfers"), List.of("Money Mule Policy: group review"),
                List.of("Customer identity not in evidence"));
        SarDraft stored = new SarDraft(UUID.randomUUID(), caseId, 1, "DRAFT", facts(), content, content, false, "claude-opus-5-5", 4000, 900,
                Instant.now(), Instant.now(), null, null);
        when(repo.create(eq(caseId), any(), any(), eq("claude-opus-5-5"), eq(4000L), eq(900L))).thenReturn(stored);

        assertEquals(stored, svc.generate(caseId));
        verify(audit).record(eq("SAR_GENERATED"), eq("SAR"), eq(stored.id().toString()), any());
        verify(repo).create(eq(caseId), eq(facts()), eq(new SarContent("Account ACC-1 shows suspected mule activity.",
                "Between 1 and 2 Dec the account sent three transfers.", List.of("Shared device DEV-X"),
                List.of("Hold outgoing transfers"), List.of("Money Mule Policy: group review"),
                List.of("Customer identity not in evidence"))), eq("claude-opus-5-5"), eq(4000L), eq(900L));
    }

    @Test
    void refusalIsNotStored() {
        var svc = service(new ModelGateway.Generated("", 100, 0, true));
        var e = assertThrows(CopilotUnavailableException.class, () -> svc.generate(caseId));
        assertEquals(422, e.status());
        verify(repo, never()).create(any(), any(), any(), any(), anyLong(), anyLong());
    }

    @Test
    void malformedOrEmptyModelOutputIsRejected() {
        assertEquals(502, assertThrows(CopilotUnavailableException.class,
                () -> service(new ModelGateway.Generated("not json", 1, 1, false)).generate(caseId)).status());
        assertEquals(502, assertThrows(CopilotUnavailableException.class,
                () -> service(new ModelGateway.Generated("{\"subject\":\"x\",\"narrative\":\"  \"}", 1, 1, false)).generate(caseId)).status());
        verify(repo, never()).create(any(), any(), any(), any(), anyLong(), anyLong());
    }

    @Test
    void approvedReportsCannotBeEdited() {
        var svc = service(null);
        UUID id = UUID.randomUUID();
        SarDraft approved = new SarDraft(id, caseId, 1, "APPROVED", facts(), new SarContent("s", "n", null, null, null, null),
                new SarContent("s", "n", null, null, null, null), false, "m", 1, 1, Instant.now(), Instant.now(), Instant.now(), "Dana");
        when(repo.find(id)).thenReturn(Optional.of(approved));

        var e = assertThrows(ApiException.class, () -> svc.edit(id, new SarContent("s", "changed", null, null, null, null)));
        assertEquals(409, e.status());
        verify(repo, never()).updateContent(any(), any());
    }

    @Test
    void editRequiresANarrativeAndSaneSizes() {
        var svc = service(null);
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> svc.edit(id, new SarContent("s", " ", null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> svc.edit(id,
                new SarContent("s", "ok", null, List.of("x".repeat(2001)), null, null)));
    }

    @Test
    void approvalNeedsAReviewerNameAndFailsIfAlreadyApproved() {
        var svc = service(null);
        UUID id = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> svc.approve(id, " "));
        SarDraft d = mock(SarDraft.class);
        when(repo.find(id)).thenReturn(Optional.of(d));
        when(repo.approve(id, "Dana")).thenReturn(false);
        assertEquals(409, assertThrows(ApiException.class, () -> svc.approve(id, "Dana")).status());
    }

    @Test
    void unknownDraftIsNotFound() {
        var svc = service(null);
        UUID id = UUID.randomUUID();
        when(repo.find(id)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ApiException.class, () -> svc.get(id)).status());
    }
}
