package lk.argus.common;

public enum RiskLevel {
    LOW, MEDIUM, HIGH;

    public static RiskLevel of(int score) {
        if (score >= 70) return HIGH;
        if (score >= 40) return MEDIUM;
        return LOW;
    }
}
