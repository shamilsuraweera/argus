package lk.argus.common;

import java.util.List;
import java.util.UUID;

/** The outcome of scoring a transaction. Score is capped at 100. */
public record RiskAssessment(UUID transactionId, int score, RiskLevel level, List<RuleHit> hits) {

    public static RiskAssessment of(UUID transactionId, List<RuleHit> hits) {
        int score = Math.min(100, hits.stream().mapToInt(RuleHit::points).sum());
        return new RiskAssessment(transactionId, score, RiskLevel.of(score), List.copyOf(hits));
    }
}
