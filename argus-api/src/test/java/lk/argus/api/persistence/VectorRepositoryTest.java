package lk.argus.api.persistence;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class VectorRepositoryTest {

    @Test
    void approximateQueriesAskForTheConfiguredAccuracy() {
        assertEquals("FETCH APPROX FIRST :n ROWS ONLY WITH TARGET ACCURACY 95", VectorRepository.fetch(true, 95));
    }

    @Test
    void exactQueriesScanEverything() {
        assertEquals("FETCH FIRST :n ROWS ONLY", VectorRepository.fetch(false, 95));
    }

    @Test
    void accuracyIsBoundedSoItCanSafelyBeInlinedIntoSql() {
        assertThrows(IllegalArgumentException.class, () -> new VectorProperties(true, 100));
        assertThrows(IllegalArgumentException.class, () -> new VectorProperties(true, 10));
        assertDoesNotThrow(() -> new VectorProperties(true, 90));
    }
}
