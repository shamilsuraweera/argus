package lk.argus.api.sar;

import java.time.Instant;
import java.util.UUID;

public record SarDraft(UUID id, UUID caseId, int version, String status, SarFacts facts, SarContent content,
                       SarContent originalContent, boolean edited, String model, long inputTokens, long outputTokens,
                       Instant createdAt, Instant updatedAt, Instant approvedAt, String approvedBy) {}
