package lk.argus.api.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Writes the chain's latest link to the application log on a schedule. Log lines are shipped away from the database,
 * so they later show whether entries were cut off the end of the audit log.
 */
@Component
class AuditAnchorLogger {

    private static final Logger log = LoggerFactory.getLogger(AuditAnchorLogger.class);
    private final AuditVerifier verifier;

    AuditAnchorLogger(AuditVerifier verifier) { this.verifier = verifier; }

    @Scheduled(initialDelay = 60_000, fixedDelay = 600_000)
    void logAnchor() {
        try {
            var a = verifier.anchor();
            log.info("audit-anchor seq={} mac={} alg={}", a.seq(), a.mac(), a.alg());
        } catch (RuntimeException e) {
            log.warn("Could not read the audit anchor: {}", e.getMessage());
        }
    }
}
