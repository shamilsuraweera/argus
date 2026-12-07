package lk.argus.api.sar;

import java.util.List;
import lk.argus.api.audit.AuditEntry;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.audit.Canonical;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Compares a report as stored now with what the audit log recorded when it was generated, edited and approved. */
@Service
public class SarIntegrity {

    public enum State { VERIFIED, MODIFIED, UNAUDITED }

    public record Result(State state, String message, Long auditSeq) {}

    private final AuditLog audit;
    private final JsonMapper json;

    public SarIntegrity(AuditLog audit, JsonMapper json) {
        this.audit = audit;
        this.json = json;
    }

    public Result check(SarDraft d) {
        List<AuditEntry> entries = audit.forTarget("SAR", d.id().toString());
        if (entries.isEmpty()) return new Result(State.UNAUDITED, "No audit record exists for this report.", null);

        AuditEntry latest = entries.get(entries.size() - 1);
        for (AuditEntry e : entries) {
            if (!audit.checkMac(e)) return new Result(State.MODIFIED, "Audit entry " + e.seq() + " for this report has been altered.", e.seq());
        }
        if (d.status().equals("APPROVED") && !latest.action().equals("SAR_APPROVED")) {
            return new Result(State.MODIFIED, "This report is marked approved but the audit log has no approval for it.", latest.seq());
        }
        JsonNode logged = json.readTree(latest.detail() == null ? "{}" : latest.detail());
        JsonNode generated = entries.get(0).detail() == null ? null : json.readTree(entries.get(0).detail());

        if (!Canonical.sha256(json, d.content()).equals(logged.path("contentSha256").asString())) {
            return new Result(State.MODIFIED, "The report's text differs from what was logged at " + describe(latest) + ".", latest.seq());
        }
        if (!Canonical.sha256(json, d.facts()).equals(logged.path("factsSha256").asString())) {
            return new Result(State.MODIFIED, "The report's evidence section differs from what was logged at " + describe(latest) + ".", latest.seq());
        }
        if (generated != null && !Canonical.sha256(json, d.originalContent()).equals(generated.path("originalSha256").asString())) {
            return new Result(State.MODIFIED, "The model's original draft was changed after it was generated.", entries.get(0).seq());
        }
        return new Result(State.VERIFIED, "Matches the audit log (" + describe(latest) + ").", latest.seq());
    }

    private static String describe(AuditEntry e) {
        return switch (e.action()) {
            case "SAR_APPROVED" -> "approval, entry " + e.seq();
            case "SAR_EDITED" -> "the last edit, entry " + e.seq();
            default -> "generation, entry " + e.seq();
        };
    }
}
