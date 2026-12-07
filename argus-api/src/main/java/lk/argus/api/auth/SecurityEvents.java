package lk.argus.api.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Append-only record of sign-ins, failures and account changes. */
@Repository
public class SecurityEvents {

    private static final Logger log = LoggerFactory.getLogger(SecurityEvents.class);
    private final JdbcClient jdbc;

    public SecurityEvents(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void record(String type, String username, String detail, String remoteAddr) {
        try {
            jdbc.sql("INSERT INTO security_events (event_type, username, detail, remote_addr) VALUES (:t, :u, :d, :ip)")
                    .param("t", type).param("u", cut(username, 100)).param("d", cut(detail, 500)).param("ip", cut(remoteAddr, 64)).update();
        } catch (RuntimeException e) {
            log.warn("Could not write security event {}: {}", type, e.getMessage()); // never block a login over logging
        }
    }

    private static String cut(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }
}
