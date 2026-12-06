package lk.argus.api.scoring;

import java.util.Optional;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;
import org.springframework.stereotype.Component;

@Component
public class HighAmountRule implements Rule {

    private final ScoringProperties props;

    public HighAmountRule(ScoringProperties props) {
        this.props = props;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction tx) {
        if (tx.amount().compareTo(props.highAmountThreshold()) < 0) return Optional.empty();
        return Optional.of(new RuleHit("HIGH_AMOUNT", 40,
                "Amount %s %s is at or above the %s threshold".formatted(
                        tx.amount().toPlainString(), tx.currency(), props.highAmountThreshold())));
    }
}
