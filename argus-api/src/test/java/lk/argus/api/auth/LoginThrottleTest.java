package lk.argus.api.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

    /** A clock the test can move. */
    private static final class Ticking extends Clock {
        Instant now = Instant.parse("2026-12-07T00:00:00Z");
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId z) { return this; }
        public Instant instant() { return now; }
    }

    @Test
    void locksAfterFiveFailuresThenReleases() {
        var clock = new Ticking();
        var t = new LoginThrottle(clock);
        for (int i = 0; i < LoginThrottle.MAX_FAILURES - 1; i++) t.failed("Dana");
        assertEquals(0, t.lockedForSeconds("dana"), "four failures do not lock");
        t.failed("DANA");
        assertTrue(t.lockedForSeconds("dana") > 0, "the fifth locks, whatever the case of the name");
        clock.now = clock.now.plus(LoginThrottle.LOCK).plus(Duration.ofSeconds(2));
        assertEquals(0, t.lockedForSeconds("dana"));
    }

    @Test
    void successClearsTheCountAndNamesAreIndependent() {
        var t = new LoginThrottle(new Ticking());
        for (int i = 0; i < 4; i++) t.failed("a");
        t.succeeded("a");
        t.failed("a");
        assertEquals(0, t.lockedForSeconds("a"));
        for (int i = 0; i < 5; i++) t.failed("b");
        assertTrue(t.lockedForSeconds("b") > 0);
        assertEquals(0, t.lockedForSeconds("a"));
    }

    @Test
    void unknownNamesLockToo() {
        var t = new LoginThrottle(new Ticking());
        for (int i = 0; i < 5; i++) t.failed("nobody-here");
        assertTrue(t.lockedForSeconds("nobody-here") > 0, "otherwise the lock would reveal which names exist");
    }
}
