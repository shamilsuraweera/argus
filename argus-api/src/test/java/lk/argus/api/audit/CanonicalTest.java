package lk.argus.api.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CanonicalTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void keyOrderDoesNotMatter() {
        var a = new LinkedHashMap<String, Object>(); a.put("x", 1); a.put("y", List.of("a", "b"));
        var b = new LinkedHashMap<String, Object>(); b.put("y", List.of("a", "b")); b.put("x", 1);
        assertEquals(Canonical.sha256(json, a), Canonical.sha256(json, b));
    }

    @Test
    void equalNumbersWithDifferentScaleMatch() {
        // Oracle may hand back 53966 for a value stored as 53966.00
        assertEquals(Canonical.sha256(json, Map.of("total", new BigDecimal("53966.00"))), Canonical.sha256(json, Map.of("total", new BigDecimal("53966"))));
        assertEquals(Canonical.sha256(json, Map.of("n", new BigDecimal("0.0"))), Canonical.sha256(json, Map.of("n", 0)));
    }

    @Test
    void realDifferencesAreCaught() {
        assertNotEquals(Canonical.sha256(json, Map.of("a", "x")), Canonical.sha256(json, Map.of("a", "y")));
        assertNotEquals(Canonical.sha256(json, Map.of("a", List.of("1", "2"))), Canonical.sha256(json, Map.of("a", List.of("2", "1"))), "list order counts");
        assertNotEquals(Canonical.sha256(json, Map.of("a", "1")), Canonical.sha256(json, Map.of("a", 1)), "a string is not a number");
    }
}
