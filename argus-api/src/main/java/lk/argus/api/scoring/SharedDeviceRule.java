package lk.argus.api.scoring;

import java.util.Optional;
import lk.argus.common.RuleHit;
import lk.argus.common.Transaction;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Real-time graph lookup: flags a device that is also used by several other accounts, which is
 * how mule rings tend to operate. Reads the ARGUS_GRAPH property graph through SQL/PGQ.
 */
@Component
public class SharedDeviceRule implements Rule {

    static final int MIN_OTHER_ACCOUNTS = 2;

    private final JdbcClient jdbc;

    public SharedDeviceRule(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction tx) {
        if (tx.deviceId() == null || tx.deviceId().isBlank()) return Optional.empty();
        int others = jdbc.sql("""
                SELECT COUNT(*) FROM GRAPH_TABLE (argus_graph
                    MATCH (d IS devices) <-[IS uses_device]- (a IS accounts)
                    WHERE d.device_id = :device AND a.account_id <> :account
                    COLUMNS (a.account_id AS other))""")
                .param("device", tx.deviceId()).param("account", tx.accountId())
                .query(Integer.class).single();
        if (others < MIN_OTHER_ACCOUNTS) return Optional.empty();
        return Optional.of(new RuleHit("SHARED_DEVICE", 25,
                "Device %s is also used by %d other accounts".formatted(tx.deviceId(), others)));
    }
}
