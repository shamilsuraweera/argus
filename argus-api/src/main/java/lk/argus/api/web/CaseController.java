package lk.argus.api.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.persistence.AlertRepository;
import lk.argus.api.persistence.AlertRepository.AlertView;
import lk.argus.api.persistence.CaseRepository;
import lk.argus.api.persistence.CaseRepository.CaseView;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cases")
public class CaseController {

    public record CaseDetail(CaseView fraudCase, List<AlertView> alerts) {}

    private final CaseRepository cases;
    private final AlertRepository alerts;
    private final AuditLog audit;

    public CaseController(CaseRepository cases, AlertRepository alerts, AuditLog audit) {
        this.cases = cases;
        this.alerts = alerts;
        this.audit = audit;
    }

    @GetMapping
    public List<CaseView> list(@RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "50") int limit) {
        if (status != null && !CaseRepository.STATUSES.contains(status.toUpperCase())) {
            throw new IllegalArgumentException("status must be one of " + CaseRepository.STATUSES);
        }
        return cases.list(status == null ? null : status.toUpperCase(), Math.clamp(limit, 1, 500));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CaseDetail> get(@PathVariable UUID id) {
        return cases.find(id)
                .map(c -> ResponseEntity.ok(new CaseDetail(c, alerts.forCase(id))))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/status")
    @Transactional
    public ResponseEntity<?> updateStatus(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        String status = body.getOrDefault("status", "").toUpperCase();
        if (!CaseRepository.STATUSES.contains(status)) {
            throw new IllegalArgumentException("status must be one of " + CaseRepository.STATUSES);
        }
        String resolution = body.get("resolution") == null ? null : body.get("resolution").toUpperCase();
        if (resolution != null && !CaseRepository.RESOLUTIONS.contains(resolution)) {
            throw new IllegalArgumentException("resolution must be one of " + CaseRepository.RESOLUTIONS);
        }
        if ("CLOSED".equals(status) && resolution == null) {
            throw new IllegalArgumentException("closing a case requires a resolution: " + CaseRepository.RESOLUTIONS);
        }
        CaseView before = cases.find(id).orElse(null);
        if (before == null || !cases.updateStatus(id, status, resolution)) return ResponseEntity.notFound().build();
        var detail = new java.util.LinkedHashMap<String, Object>();
        detail.put("from", before.status());
        detail.put("to", status);
        if (resolution != null) detail.put("resolution", resolution);
        audit.record("CASE_STATUS_CHANGED", "CASE", id.toString(), detail);
        return ResponseEntity.ok(cases.find(id).orElseThrow());
    }
}
