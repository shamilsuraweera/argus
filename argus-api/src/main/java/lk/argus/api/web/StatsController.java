package lk.argus.api.web;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lk.argus.api.graph.RingService;
import lk.argus.api.persistence.StatsRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatsController {

    private final StatsRepository stats;
    private final RingService rings;

    public StatsController(StatsRepository stats, RingService rings) {
        this.stats = stats;
        this.rings = rings;
    }

    /** Headline numbers for the dashboard. */
    @GetMapping("/api/stats")
    public Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("transactions", stats.transactions());
        out.put("flaggedTransactions", stats.flaggedTransactions());
        out.put("alerts", stats.alerts());
        out.put("rings", rings.detect(3).size());
        out.put("casesByStatus", stats.casesByStatus());
        out.put("alertsByScore", stats.alertsByScore());
        out.put("generatedAt", Instant.now());
        return out;
    }
}
