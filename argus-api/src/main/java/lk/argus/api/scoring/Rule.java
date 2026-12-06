package lk.argus.api.scoring;

import java.util.Optional;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;

/** A single fraud rule. Add new rules by implementing this and registering a bean. */
public interface Rule {
    Optional<RuleHit> evaluate(Transaction tx);
}
