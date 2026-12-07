package lk.argus.api.sar;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.graph.RingService;
import lk.argus.api.persistence.AlertRepository;
import lk.argus.api.persistence.CaseRepository;
import lk.argus.api.persistence.CaseRepository.CaseView;
import lk.argus.api.persistence.VectorRepository;
import lk.argus.api.sar.SarRepository.TxTotals;
import lk.argus.api.vector.CaseSummaryService;
import lk.argus.api.vector.Embedder;
import lk.argus.api.web.ApiException;
import org.springframework.stereotype.Component;

/** Collects everything a report needs from Argus's own data, without involving the model. */
@Component
public class SarEvidence {

    static final int MAX_TRANSACTIONS = 40;
    private static final String POLICY_QUERY =
            "suspicious activity report filing requirements, escalation and actions for suspected fraud or mule accounts";

    private final CaseRepository cases;
    private final AlertRepository alerts;
    private final VectorRepository vectors;
    private final SarRepository sar;
    private final RingService rings;
    private final CaseSummaryService summaries;
    private final Embedder embedder;

    public SarEvidence(CaseRepository cases, AlertRepository alerts, VectorRepository vectors, SarRepository sar,
                       RingService rings, CaseSummaryService summaries, Embedder embedder) {
        this.cases = cases;
        this.alerts = alerts;
        this.vectors = vectors;
        this.sar = sar;
        this.rings = rings;
        this.summaries = summaries;
        this.embedder = embedder;
    }

    public SarFacts gather(UUID caseId) {
        CaseView c = cases.find(caseId).orElseThrow(() -> new ApiException(404, "No case with id " + caseId));
        if (alerts.forCase(caseId).isEmpty()) {
            throw new ApiException(409, "This case has no alerts, so there is nothing to report yet.");
        }
        TxTotals totals = sar.totals(caseId);
        Map<String, Integer> rules = vectors.ruleCounts(caseId);
        Map<String, Integer> countries = vectors.countryCounts(caseId);

        SarFacts.Ring ring = c.accountId() == null ? null : rings.ringOf(c.accountId(), 3)
                .map(r -> new SarFacts.Ring(r.size(), r.accounts(), r.sharedDevices(), r.transferCycles().size())).orElse(null);

        summaries.ensureFresh(caseId);
        List<SarFacts.SimilarCase> similar = vectors.similarToCase(caseId, 3, true).stream()
                .map(s -> new SarFacts.SimilarCase(s.id(), s.accountId(), s.resolution(), Math.round(s.similarity() * 100) / 100.0)).toList();

        List<SarFacts.PolicyPassage> policies = vectors.searchPolicies(Embedder.literal(embedder.embed(POLICY_QUERY)), 3).stream()
                .map(h -> new SarFacts.PolicyPassage(h.title(), h.chunkNo(), h.content())).toList();

        Map<String, BigDecimal> byCurrency = totals.byCurrency();
        return new SarFacts(caseId, c.title(), c.accountId(), c.status(), c.alertCount(), c.maxScore(), totals.count(),
                byCurrency, totals.first(), totals.last(), rules, countries, ring,
                sar.topTransactions(caseId, MAX_TRANSACTIONS), similar, policies);
    }
}
