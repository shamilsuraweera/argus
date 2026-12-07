package lk.argus.api.web;

import java.util.List;
import lk.argus.api.audit.AuditEntry;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.audit.AuditVerifier;
import lk.argus.api.audit.AuditVerifier.Anchor;
import lk.argus.api.audit.AuditVerifier.Verification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only views of the audit log. Managers and administrators only; nothing here can change the log. */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditLog audit;
    private final AuditVerifier verifier;

    public AuditController(AuditLog audit, AuditVerifier verifier) {
        this.audit = audit;
        this.verifier = verifier;
    }

    /** Newest first. Pass the lowest seq of the page you have as {@code before} to get the next page. */
    @GetMapping
    public List<AuditEntry> list(@RequestParam(defaultValue = "100") int limit, @RequestParam(required = false) String action,
                                 @RequestParam(required = false) String actor, @RequestParam(required = false) Long before) {
        return audit.list(Math.clamp(limit, 1, 500), action, actor, before);
    }

    /** Re-checks the whole log. Pass a previously saved anchor to also prove nothing was cut off the end. */
    @GetMapping("/verify")
    public Verification verify(@RequestParam(required = false) Long anchorSeq, @RequestParam(required = false) String anchorMac) {
        if ((anchorSeq == null) != (anchorMac == null)) throw new IllegalArgumentException("give both anchorSeq and anchorMac, or neither");
        return verifier.verify(anchorSeq, anchorMac);
    }

    /** The latest link of the chain. Keep a copy outside the database. */
    @GetMapping("/anchor")
    public Anchor anchor() { return verifier.anchor(); }
}
