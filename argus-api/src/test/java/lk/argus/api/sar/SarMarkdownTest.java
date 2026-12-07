package lk.argus.api.sar;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SarMarkdownTest {

    private SarDraft draft(String status, boolean edited) {
        var facts = new SarFacts(UUID.randomUUID(), "Suspicious activity on ACC-R1-1", "ACC-R1-1", "OPEN", 9, 100, 9,
                Map.of("USD", new BigDecimal("123456.5")), Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-02T10:00:00Z"),
                Map.of("HIGH_AMOUNT", 9), Map.of("KP", 5), new SarFacts.Ring(4, List.of("ACC-R1-1", "ACC-R1-2"), List.of("DEV-RING-1"), 1),
                List.of(new SarFacts.TxLine(UUID.randomUUID(), Instant.parse("2026-12-01T10:00:00Z"), new BigDecimal("25000"), "USD", "KP", "ACC-2", "DEV-RING-1", 100)),
                List.of(), List.of());
        var original = new SarContent("Subject line.", "Narrative text.", List.of("Indicator A"), List.of("Action A"), List.of("Policy: applies"), List.of("Gap A"));
        var content = edited ? new SarContent("Subject line.", "Edited narrative.", List.of("Indicator A"), List.of("Action A"), List.of("Policy: applies"), List.of("Gap A")) : original;
        return new SarDraft(UUID.randomUUID(), facts.caseId(), 2, status, facts, content, original, edited, "claude-opus-5-5",
                100, 50, Instant.parse("2026-12-07T00:00:00Z"), Instant.parse("2026-12-07T00:00:00Z"),
                status.equals("APPROVED") ? Instant.parse("2026-12-07T01:00:00Z") : null, status.equals("APPROVED") ? "Dana Perera" : null);
    }

    @Test
    void draftIsMarkedAndContainsAllSections() {
        String md = SarMarkdown.render(draft("DRAFT", false));
        assertTrue(md.startsWith("# Suspicious Activity Report: DRAFT v2"));
        assertTrue(md.contains("An analyst must review and edit it before filing"));
        for (String s : List.of("ACC-R1-1", "123456.50 USD", "Shared devices:** DEV-RING-1", "## Subject", "Narrative text.",
                "- Indicator A", "- Action A", "- Policy: applies", "- Gap A", "| 25000 USD | KP | ACC-2 | DEV-RING-1 | 100 |", "not edited")) {
            assertTrue(md.contains(s), "missing: " + s);
        }
    }

    @Test
    void approvedReportNamesTheReviewerAndEditsAreDisclosed() {
        String md = SarMarkdown.render(draft("APPROVED", true));
        assertTrue(md.startsWith("# Suspicious Activity Report: APPROVED v2"));
        assertFalse(md.contains("must review and edit it before filing"));
        assertTrue(md.contains("Edited narrative."));
        assertTrue(md.contains("edited by an analyst"));
        assertTrue(md.contains("Approved by Dana Perera"));
    }
}
