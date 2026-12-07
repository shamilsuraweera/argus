package lk.argus.api.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Locks a username out for a while after repeated failed logins. Applies to any name, existing or not,
 * so the response never reveals which usernames are real. In memory: a restart clears it.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK = Duration.ofMinutes(5);

    private record State(int failures, Instant lockedUntil) {}

    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle() { this(Clock.systemUTC()); }

    LoginThrottle(Clock clock) { this.clock = clock; }

    private static String key(String username) { return username == null ? "" : username.trim().toLowerCase(); }

    /** Seconds left on the lock, or 0 if the name may try. */
    public long lockedForSeconds(String username) {
        State s = states.get(key(username));
        if (s == null || s.lockedUntil() == null) return 0;
        long left = Duration.between(clock.instant(), s.lockedUntil()).toSeconds() + 1;
        if (left <= 0) { states.remove(key(username)); return 0; }
        return left;
    }

    public void failed(String username) {
        states.merge(key(username), new State(1, null), (old, one) -> {
            int n = old.failures() + 1;
            return n >= MAX_FAILURES ? new State(0, clock.instant().plus(LOCK)) : new State(n, old.lockedUntil());
        });
    }

    public void succeeded(String username) { states.remove(key(username)); }
}
