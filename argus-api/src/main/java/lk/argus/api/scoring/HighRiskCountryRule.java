package lk.argus.api.scoring;

import java.util.Optional;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;
import org.springframework.stereotype.Component;

@Component
public class HighRiskCountryRule implements Rule {

    private final ScoringProperties props;

    public HighRiskCountryRule(ScoringProperties props) {
        this.props = props;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction tx) {
        if (tx.country() == null || !props.highRiskCountries().contains(tx.country().toUpperCase())) {
            return Optional.empty();
        }
        return Optional.of(new RuleHit("HIGH_RISK_COUNTRY", 35, "Transaction originates from " + tx.country()));
    }
}
