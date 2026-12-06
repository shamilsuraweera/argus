package lk.argus.common;

/** One rule that fired for a transaction, with the points it contributes to the risk score. */
public record RuleHit(String rule, int points, String reason) {}
