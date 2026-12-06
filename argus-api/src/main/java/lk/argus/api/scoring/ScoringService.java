package lk.argus.api.scoring;

import java.util.List;
import lk.argus.common.RiskAssessment;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;
import org.springframework.stereotype.Service;

@Service
public class ScoringService {

    private final List<Rule> rules;

    public ScoringService(List<Rule> rules) {
        this.rules = rules;
    }

    public RiskAssessment score(Transaction tx) {
        List<RuleHit> hits = rules.stream()
                .map(rule -> rule.evaluate(tx))
                .flatMap(java.util.Optional::stream)
                .toList();
        return RiskAssessment.of(tx.id(), hits);
    }
}
