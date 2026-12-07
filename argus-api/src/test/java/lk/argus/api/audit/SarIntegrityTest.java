package lk.argus.api.audit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import lk.argus.api.sar.SarDraft;
import lk.argus.api.sar.SarFacts;
import lk.argus.api.sar.SarContent;
import lk.argus.api.sar.SarIntegrity;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** SarIntegrity decides from log entries, so it can be tested against hand-built chains. */
class SarIntegrityTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final AuditLog audit = mock(AuditLog.class);
    private final SarIntegrity integrity = new SarIntegrity(audit, json);
    private final UUID id = UUID.randomUUID();

    private SarFacts facts() {
        return new SarFacts(UUID.randomUUID(), "t", "ACC-1", "OPEN", 1, 100, 1, java.util.Map.of("USD", new java.math.BigDecimal("500.00")),
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-02T00:00:00Z"), java.util.Map.of(), java.util.Map.of(), null,
                java.util.List.of(), java.util.List.of(), java.util.List.of());
    }

    private SarDraft draft(String status, String narrative) {
        var original = new SarContent("s", "original", null, null, null, null);
        var content = new SarContent("s", narrative, null, null, null, null);
        return new SarDraft(id, UUID.randomUUID(), 1, status, facts(), content, original, !narrative.equals("original"), "m", 1, 1,
                Instant.now(), Instant.now(), null, null);
    }

    private AuditEntry entry(long seq, String action, SarDraft d) {
        String detail = json.writeValueAsString(java.util.Map.of(
                "contentSha256", Canonical.sha256(json, d.content()), "originalSha256", Canonical.sha256(json, d.originalContent()),
                "factsSha256", Canonical.sha256(json, d.facts())));
        return new AuditEntry(UUID.randomUUID(), seq, Instant.now(), "dana", action, "SAR", id.toString(), detail, null, "p", "m", "SHA-256");
    }

    @Test
    void reportMatchingItsLogIsVerified() {
        SarDraft d = draft("DRAFT", "original");
        when(audit.forTarget("SAR", id.toString())).thenReturn(java.util.List.of(entry(1, "SAR_GENERATED", d)));
        when(audit.checkMac(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        assertTrue(integrity.check(d).state() == SarIntegrity.State.VERIFIED);
    }

    @Test
    void textChangedBehindTheApplicationsBackIsCaught() {
        SarDraft logged = draft("APPROVED", "what the manager approved");
        SarDraft tampered = draft("APPROVED", "quietly rewritten");
        when(audit.forTarget("SAR", id.toString())).thenReturn(java.util.List.of(entry(1, "SAR_GENERATED", logged), entry(2, "SAR_APPROVED", logged)));
        when(audit.checkMac(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        var r = integrity.check(tampered);
        assertTrue(r.state() == SarIntegrity.State.MODIFIED, r.message());
    }

    @Test
    void approvedWithoutAnApprovalEntryIsSuspicious() {
        SarDraft d = draft("APPROVED", "original");
        when(audit.forTarget("SAR", id.toString())).thenReturn(java.util.List.of(entry(1, "SAR_GENERATED", d)));
        when(audit.checkMac(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        assertTrue(integrity.check(d).state() == SarIntegrity.State.MODIFIED);
    }

    @Test
    void alteredLogEntryIsCaughtAndMissingLogIsReported() {
        SarDraft d = draft("DRAFT", "original");
        when(audit.forTarget("SAR", id.toString())).thenReturn(java.util.List.of(entry(1, "SAR_GENERATED", d)));
        when(audit.checkMac(org.mockito.ArgumentMatchers.any())).thenReturn(false);
        assertTrue(integrity.check(d).state() == SarIntegrity.State.MODIFIED);
        when(audit.forTarget("SAR", id.toString())).thenReturn(java.util.List.of());
        assertTrue(integrity.check(d).state() == SarIntegrity.State.UNAUDITED);
    }

    @Test
    void sizeOfRecordsDoesNotAffectHashesOfEqualContent() {
        assertFalse(Canonical.sha256(json, draft("DRAFT", "a").content()).equals(Canonical.sha256(json, draft("DRAFT", "b").content())));
    }
}
