package lk.argus.api.sar;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Facts computed from Argus data. None of this is written by the model, so it can be trusted as is. */
public record SarFacts(UUID caseId, String caseTitle, String accountId, String caseStatus, int alertCount, int topScore,
                       int transactionCount, Map<String, BigDecimal> totalByCurrency, Instant firstActivity,
                       Instant lastActivity, Map<String, Integer> rulesTriggered, Map<String, Integer> countries,
                       Ring ring, List<TxLine> transactions, List<SimilarCase> similarCases, List<PolicyPassage> policies) {

    public record Ring(int size, List<String> accounts, List<String> sharedDevices, int transferLoops) {}

    public record TxLine(UUID id, Instant at, BigDecimal amount, String currency, String country,
                         String counterparty, String device, int score) {}

    public record SimilarCase(UUID id, String accountId, String outcome, double similarity) {}

    public record PolicyPassage(String title, int passage, String text) {}
}
