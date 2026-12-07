package lk.argus.api.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditEntry(UUID id, long seq, Instant occurredAt, String actor, String action, String targetType,
                         String targetId, String detail, String remoteAddr, String prevMac, String entryMac, String macAlg) {}
