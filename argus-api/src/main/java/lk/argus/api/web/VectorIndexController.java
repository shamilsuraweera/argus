package lk.argus.api.web;

import lk.argus.api.audit.AuditLog;
import lk.argus.api.vector.VectorIndexService;
import lk.argus.api.vector.VectorIndexService.Status;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vector/indexes")
public class VectorIndexController {

    private final VectorIndexService indexes;
    private final AuditLog audit;

    public VectorIndexController(VectorIndexService indexes, AuditLog audit) {
        this.indexes = indexes;
        this.audit = audit;
    }

    @GetMapping
    public Status status() { return indexes.status(); }

    /** Administrators only. Re-centres the indexes after the data has changed a lot. */
    @PostMapping("/rebuild")
    public Status rebuild() {
        Status s = indexes.rebuild();
        audit.record("VECTOR_INDEX_REBUILT", "INDEX", null, java.util.Map.of("indexes", s.indexes().stream().map(i -> i.name()).toList()));
        return s;
    }
}
