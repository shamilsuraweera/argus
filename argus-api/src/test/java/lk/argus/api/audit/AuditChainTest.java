package lk.argus.api.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuditChainTest {

    private static final Instant AT = Instant.parse("2026-12-07T10:00:00.123456Z");
    private static final byte[] KEY = "secret-key".getBytes(StandardCharsets.UTF_8);

    private static String canon(String prev, long seq, String actor, String detail) {
        return AuditChain.canonical(prev, seq, AT, actor, "CASE_STATUS_CHANGED", "CASE", "c1", detail, "10.0.0.1");
    }

    @Test
    void sameInputGivesTheSameHash() {
        assertEquals(AuditChain.mac(KEY, canon("p", 1, "dana", "{}")), AuditChain.mac(KEY, canon("p", 1, "dana", "{}")));
    }

    @Test
    void changingAnyFieldChangesTheHash() {
        String base = AuditChain.mac(KEY, canon("p", 1, "dana", "{}"));
        assertNotEquals(base, AuditChain.mac(KEY, canon("q", 1, "dana", "{}")), "previous link");
        assertNotEquals(base, AuditChain.mac(KEY, canon("p", 2, "dana", "{}")), "sequence");
        assertNotEquals(base, AuditChain.mac(KEY, canon("p", 1, "evil", "{}")), "actor");
        assertNotEquals(base, AuditChain.mac(KEY, canon("p", 1, "dana", "{\"x\":1}")), "detail");
        assertNotEquals(base, AuditChain.mac(KEY, AuditChain.canonical("p", 1, AT.plusNanos(1000), "dana", "CASE_STATUS_CHANGED", "CASE", "c1", "{}", "10.0.0.1")), "time");
    }

    @Test
    void fieldBoundariesCannotBeShifted() {
        // without length prefixes, moving a character from one field to the next could give the same string
        assertNotEquals(
                AuditChain.canonical("p", 1, AT, "ab", "c", null, null, null, null),
                AuditChain.canonical("p", 1, AT, "a", "bc", null, null, null, null));
        assertNotEquals(
                AuditChain.canonical("p", 1, AT, null, "x", null, null, null, null),
                AuditChain.canonical("p", 1, AT, "", "x", null, null, null, null), "null is not empty");
    }

    @Test
    void theKeyMattersAndPlainModeIsPlainSha256() {
        String c = canon("p", 1, "dana", "{}");
        assertNotEquals(AuditChain.mac(KEY, c), AuditChain.mac("other".getBytes(StandardCharsets.UTF_8), c), "another key cannot forge");
        assertNotEquals(AuditChain.mac(KEY, c), AuditChain.mac(null, c));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", AuditChain.sha256("abc"));
        assertEquals(64, AuditChain.mac(KEY, c).length());
    }
}
