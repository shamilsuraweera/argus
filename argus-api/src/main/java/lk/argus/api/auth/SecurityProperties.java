package lk.argus.api.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param ingestKey     shared secret that machine clients (the simulator) send as X-Api-Key; random per start if blank
 * @param adminPassword password for the first admin account; random (and logged once) if blank
 */
@ConfigurationProperties("argus.security")
public record SecurityProperties(String ingestKey, String adminPassword) {}
