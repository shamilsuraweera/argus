package lk.argus.api.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.persistence.CaseRepository;
import lk.argus.api.persistence.VectorRepository;
import lk.argus.api.persistence.VectorRepository.PolicyDoc;
import lk.argus.api.persistence.VectorRepository.PolicyHit;
import lk.argus.api.persistence.VectorRepository.SimilarCase;
import lk.argus.api.audit.AuditChain;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.vector.CaseSummaryService;
import lk.argus.api.vector.Embedder;
import lk.argus.api.vector.PolicyService;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Vector search endpoints: similar cases, free-text case search, and policy retrieval. */
@RestController
public class SearchController {

    private final VectorRepository vectors;
    private final CaseRepository cases;
    private final CaseSummaryService summaries;
    private final PolicyService policies;
    private final Embedder embedder;
    private final AuditLog audit;

    public SearchController(VectorRepository vectors, CaseRepository cases, CaseSummaryService summaries,
                            PolicyService policies, Embedder embedder, AuditLog audit) {
        this.audit = audit;
        this.vectors = vectors;
        this.cases = cases;
        this.summaries = summaries;
        this.policies = policies;
        this.embedder = embedder;
    }

    /** Past cases that look like this one. resolvedOnly=true shows only cases with a known outcome. */
    @GetMapping("/api/cases/{id}/similar")
    public ResponseEntity<List<SimilarCase>> similar(@PathVariable UUID id,
                                                     @RequestParam(defaultValue = "5") int limit,
                                                     @RequestParam(defaultValue = "false") boolean resolvedOnly) {
        if (cases.find(id).isEmpty()) return ResponseEntity.notFound().build();
        summaries.ensureFresh(id);
        return ResponseEntity.ok(vectors.similarToCase(id, Math.clamp(limit, 1, 50), resolvedOnly));
    }

    @GetMapping("/api/search/cases")
    public List<SimilarCase> searchCases(@RequestParam String q, @RequestParam(defaultValue = "5") int limit) {
        requireText(q);
        return vectors.searchCases(Embedder.literal(embedder.embed(q)), Math.clamp(limit, 1, 50));
    }

    @GetMapping("/api/policies")
    public List<PolicyDoc> listPolicies() {
        return vectors.policies();
    }

    @PostMapping("/api/policies")
    @Transactional
    public Map<String, Object> addPolicy(@RequestBody Map<String, String> body) {
        requireText(body.get("title"));
        requireText(body.get("content"));
        UUID id = policies.add(body.get("title"), body.get("content"));
        String title = body.get("title");
        audit.record("POLICY_ADDED", "POLICY", id.toString(), Map.of("title", title.length() > 200 ? title.substring(0, 200) : title,
                "contentSha256", AuditChain.sha256(body.get("content"))));
        return Map.of("id", id);
    }

    @DeleteMapping("/api/policies/{id}")
    @Transactional
    public ResponseEntity<Void> deletePolicy(@PathVariable UUID id) {
        String title = vectors.policies().stream().filter(p -> p.id().equals(id)).map(PolicyDoc::title).findFirst().orElse(null);
        if (!vectors.deletePolicy(id)) return ResponseEntity.notFound().build();
        audit.record("POLICY_DELETED", "POLICY", id.toString(), title == null ? null : Map.of("title", title.length() > 200 ? title.substring(0, 200) : title));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/policies/search")
    public List<PolicyHit> searchPolicies(@RequestParam String q, @RequestParam(defaultValue = "3") int limit) {
        requireText(q);
        return policies.search(q, Math.clamp(limit, 1, 20));
    }

    private static void requireText(String s) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("text is required");
    }
}
