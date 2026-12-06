package lk.argus.api.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lk.argus.common.RiskAssessment;
import lk.argus.common.RiskLevel;
import lk.argus.common.Transaction;
import org.junit.jupiter.api.Test;

class ScoringServiceTest {

    private final ScoringProperties props =
            new ScoringProperties(new BigDecimal("10000"), 60, 5, Set.of("KP", "IR"));

    private ScoringService service() {
        return new ScoringService(List.of(
                new HighAmountRule(props), new HighRiskCountryRule(props), new VelocityRule(props)));
    }

    private Transaction tx(String account, String amount, String country) {
        return new Transaction(null, account, "ACC-X", new BigDecimal(amount), "USD", country, "DEV-1", Instant.now());
    }

    @Test
    void ordinaryTransactionIsLowRisk() {
        RiskAssessment r = service().score(tx("ACC-1", "50.00", "LK"));
        assertEquals(0, r.score());
        assertEquals(RiskLevel.LOW, r.level());
        assertTrue(r.hits().isEmpty());
    }

    @Test
    void largeAmountFromRiskyCountryIsHigh() {
        RiskAssessment r = service().score(tx("ACC-2", "25000.00", "KP"));
        assertEquals(75, r.score());
        assertEquals(RiskLevel.HIGH, r.level());
        assertEquals(2, r.hits().size());
    }

    @Test
    void rapidFireTransactionsTriggerVelocity() {
        ScoringService svc = service();
        RiskAssessment last = null;
        for (int i = 0; i < 7; i++) last = svc.score(tx("ACC-3", "10.00", "LK"));
        assertTrue(last.hits().stream().anyMatch(h -> h.rule().equals("VELOCITY")));
    }
}
