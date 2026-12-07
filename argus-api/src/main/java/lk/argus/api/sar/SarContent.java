package lk.argus.api.sar;

import java.util.List;
import java.util.Map;

/** The written parts of a report. The model produces these; the analyst can edit them. */
public record SarContent(String subject, String narrative, List<String> suspiciousIndicators,
                         List<String> recommendedActions, List<String> policyReferences, List<String> dataGaps) {

    public SarContent {
        subject = subject == null ? "" : subject;
        narrative = narrative == null ? "" : narrative;
        suspiciousIndicators = suspiciousIndicators == null ? List.of() : List.copyOf(suspiciousIndicators);
        recommendedActions = recommendedActions == null ? List.of() : List.copyOf(recommendedActions);
        policyReferences = policyReferences == null ? List.of() : List.copyOf(policyReferences);
        dataGaps = dataGaps == null ? List.of() : List.copyOf(dataGaps);
    }

    private static Map<String, Object> strings() {
        return Map.of("type", "array", "items", Map.of("type", "string"));
    }

    /** JSON schema that constrains the model's output to exactly these fields. */
    public static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "additionalProperties", false,
            "required", List.of("subject", "narrative", "suspiciousIndicators", "recommendedActions", "policyReferences", "dataGaps"),
            "properties", Map.of(
                    "subject", Map.of("type", "string"),
                    "narrative", Map.of("type", "string"),
                    "suspiciousIndicators", strings(),
                    "recommendedActions", strings(),
                    "policyReferences", strings(),
                    "dataGaps", strings()));
}
