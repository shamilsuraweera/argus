package lk.argus.api.audit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param key secret for the audit chain's HMAC; keep it outside the database. If blank the chain is plain SHA-256. */
@ConfigurationProperties("argus.audit")
public record AuditProperties(String key) {}
