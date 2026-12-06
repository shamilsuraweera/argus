package lk.argus.api.scoring;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;
import org.springframework.stereotype.Component;

/** Flags accounts that transact too often inside a sliding window. In-memory for now. */
@Component
public class VelocityRule implements Rule {

    private final Duration window;
    private final int max;
    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();

    public VelocityRule(ScoringProperties props) {
        this.window = Duration.ofSeconds(props.velocityWindowSeconds());
        this.max = props.velocityMaxTransactions();
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction tx) {
        Deque<Instant> times = recent.computeIfAbsent(tx.accountId(), k -> new ArrayDeque<>());
        int count;
        synchronized (times) {
            Instant cutoff = tx.timestamp().minus(window);
            while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) times.pollFirst();
            times.addLast(tx.timestamp());
            count = times.size();
        }
        if (count <= max) return Optional.empty();
        return Optional.of(new RuleHit("VELOCITY", 30,
                "%d transactions in %ds from account %s".formatted(count, window.toSeconds(), tx.accountId())));
    }
}
