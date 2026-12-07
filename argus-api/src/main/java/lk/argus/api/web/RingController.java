package lk.argus.api.web;

import java.util.List;
import lk.argus.api.graph.RingService;
import lk.argus.api.graph.RingService.GraphView;
import lk.argus.api.graph.RingService.Ring;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rings")
public class RingController {

    private final RingService rings;

    public RingController(RingService rings) {
        this.rings = rings;
    }

    @GetMapping
    public List<Ring> list(@RequestParam(defaultValue = "3") int minSize) {
        return rings.detect(Math.max(2, minSize));
    }

    @GetMapping("/by-account/{accountId}")
    public ResponseEntity<Ring> byAccount(@PathVariable String accountId,
                                          @RequestParam(defaultValue = "2") int minSize) {
        return rings.ringOf(accountId, Math.max(2, minSize))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Nodes and edges of the ring an account belongs to, ready to draw. */
    @GetMapping("/by-account/{accountId}/graph")
    public ResponseEntity<GraphView> graph(@PathVariable String accountId) {
        return rings.graphOf(accountId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
