package lk.argus.api.web;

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

    public VectorIndexController(VectorIndexService indexes) { this.indexes = indexes; }

    @GetMapping
    public Status status() { return indexes.status(); }

    /** Administrators only. Re-centres the indexes after the data has changed a lot. */
    @PostMapping("/rebuild")
    public Status rebuild() { return indexes.rebuild(); }
}
