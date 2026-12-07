package lk.argus.api.vector;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lk.argus.api.graph.RingService;
import lk.argus.api.persistence.VectorRepository;
import lk.argus.api.persistence.VectorRepository.CaseFacts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Describes each case in plain text and embeds that description, so cases can be compared by meaning.
 * Cases are re-embedded in the background after new alerts arrive.
 */
@Service
public class CaseSummaryService {

    private static final Logger log = LoggerFactory.getLogger(CaseSummaryService.class);

    private final VectorRepository vectors;
    private final RingService rings;
    private final Embedder embedder;

    public CaseSummaryService(VectorRepository vectors, RingService rings, Embedder embedder) {
        this.vectors = vectors;
        this.rings = rings;
        this.embedder = embedder;
    }

    @Scheduled(initialDelay = 10_000, fixedDelay = 10_000)
    public void refreshStale() {
        for (UUID id : vectors.staleCases(20)) {
            try {
                refresh(id);
            } catch (RuntimeException e) {
                log.warn("Could not embed case {}: {}", id, e.getMessage());
            }
        }
    }

    /** Rebuilds and embeds the summary if the case is stale or has none yet. */
    public void ensureFresh(UUID caseId) {
        if (vectors.isStale(caseId)) refresh(caseId);
    }

    public void refresh(UUID caseId) {
        Optional<CaseFacts> facts = vectors.caseFacts(caseId);
        if (facts.isEmpty()) return;
        String summary = describe(facts.get(), vectors.ruleCounts(caseId), vectors.countryCounts(caseId),
                facts.get().accountId() == null ? Optional.empty() : rings.ringOf(facts.get().accountId(), 3));
        vectors.saveSummary(caseId, summary, Embedder.literal(embedder.embed(summary)), facts.get().alerts());
    }

    static String describe(CaseFacts f, Map<String, Integer> rules, Map<String, Integer> countries,
                           Optional<RingService.Ring> ring) {
        StringBuilder sb = new StringBuilder("Fraud case on account %s: %d alerts, highest risk score %d, total amount %s."
                .formatted(f.accountId(), f.alerts(), f.topScore(), f.totalAmount().setScale(0, java.math.RoundingMode.HALF_UP)));
        if (!rules.isEmpty()) {
            sb.append(" Rules triggered: ").append(rules.entrySet().stream()
                    .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", "))).append('.');
        }
        if (!countries.isEmpty()) {
            sb.append(" Transaction countries: ").append(countries.entrySet().stream()
                    .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", "))).append('.');
        }
        ring.ifPresent(r -> {
            sb.append(" Part of a ring of %d accounts".formatted(r.size()));
            if (!r.sharedDevices().isEmpty()) sb.append(" sharing device ").append(String.join(", ", r.sharedDevices()));
            if (!r.transferCycles().isEmpty()) sb.append(" with circular money transfers between accounts");
            sb.append('.');
        });
        return sb.toString();
    }
}
