package lk.argus.api.audit;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Refuses to start if the configured key cannot continue the existing chain. Carrying on would append entries that no
 * later check could validate, which is also how a chain would be quietly downgraded.
 */
@Component
class AuditStartupCheck implements ApplicationRunner {

    private final AuditLog audit;

    AuditStartupCheck(AuditLog audit) { this.audit = audit; }

    @Override
    public void run(ApplicationArguments args) {
        AuditEntry latest = audit.latest();
        if (latest == null || !AuditChain.HMAC.equals(latest.macAlg())) return;
        if (!audit.keyed()) {
            throw new IllegalStateException("The audit log is HMAC-protected but ARGUS_AUDIT_KEY is not set. "
                    + "Set the key the log was written with; starting without it would add entries nothing could verify.");
        }
        if (!audit.checkMac(latest)) {
            throw new IllegalStateException("ARGUS_AUDIT_KEY does not match the key the audit log was written with "
                    + "(or its latest entry was altered). Check the key; starting with a different one would break the chain.");
        }
    }
}
