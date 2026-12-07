package lk.argus.api.persistence;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lk.argus.common.RiskAssessment;
import lk.argus.common.Transaction;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionRepository {

    private final JdbcClient jdbc;

    public TransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Makes sure the account and its counterparty exist, then locks the account row so work on one
     * account is serialized. Accounts are created in sorted order so concurrent requests cannot deadlock.
     */
    public void ensureAndLockAccount(String accountId, String country, String counterpartyId) {
        java.util.TreeSet<String> ids = new java.util.TreeSet<>();
        ids.add(accountId);
        if (counterpartyId != null && !counterpartyId.isBlank()) ids.add(counterpartyId);
        for (String id : ids) ensureAccount(id, id.equals(accountId) ? country : null);
        jdbc.sql("SELECT account_id FROM accounts WHERE account_id = :id FOR UPDATE")
                .param("id", accountId).query().singleValue();
    }

    private void ensureAccount(String id, String country) {
        try {
            jdbc.sql("""
                    MERGE INTO accounts a USING (SELECT :id AS account_id FROM dual) s
                    ON (a.account_id = s.account_id)
                    WHEN NOT MATCHED THEN INSERT (account_id, country) VALUES (s.account_id, :country)""")
                    .param("id", id).param("country", country).update();
        } catch (DuplicateKeyException raced) {
            // another request created the same account concurrently; that is fine
        }
    }

    /** Keeps the graph tables (device vertex, account-device and transfer edges) current. Account row must be locked. */
    public void recordGraph(Transaction tx) {
        OffsetDateTime at = OffsetDateTime.ofInstant(tx.timestamp(), ZoneOffset.UTC);
        if (tx.deviceId() != null && !tx.deviceId().isBlank()) {
            try {
                jdbc.sql("""
                        MERGE INTO devices d USING (SELECT :id AS device_id FROM dual) s
                        ON (d.device_id = s.device_id)
                        WHEN NOT MATCHED THEN INSERT (device_id) VALUES (s.device_id)""")
                        .param("id", tx.deviceId()).update();
            } catch (DuplicateKeyException raced) {
                // created concurrently by another account's transaction
            }
            jdbc.sql("""
                    MERGE INTO account_devices e
                    USING (SELECT :account AS account_id, :device AS device_id FROM dual) s
                    ON (e.account_id = s.account_id AND e.device_id = s.device_id)
                    WHEN MATCHED THEN UPDATE SET e.tx_count = e.tx_count + 1, e.last_seen = GREATEST(e.last_seen, :at)
                    WHEN NOT MATCHED THEN INSERT (account_id, device_id, tx_count, last_seen) VALUES (s.account_id, s.device_id, 1, :at)""")
                    .param("account", tx.accountId()).param("device", tx.deviceId()).param("at", at).update();
        }
        if (tx.counterpartyId() != null && !tx.counterpartyId().isBlank()) {
            jdbc.sql("""
                    MERGE INTO account_transfers e
                    USING (SELECT :account AS account_id, :cp AS counterparty_id FROM dual) s
                    ON (e.account_id = s.account_id AND e.counterparty_id = s.counterparty_id)
                    WHEN MATCHED THEN UPDATE SET e.transfer_count = e.transfer_count + 1,
                                                 e.total_amount = e.total_amount + :amount,
                                                 e.last_at = GREATEST(e.last_at, :at)
                    WHEN NOT MATCHED THEN INSERT (account_id, counterparty_id, transfer_count, total_amount, last_at)
                                          VALUES (s.account_id, s.counterparty_id, 1, :amount, :at)""")
                    .param("account", tx.accountId()).param("cp", tx.counterpartyId())
                    .param("amount", tx.amount()).param("at", at).update();
        }
    }

    public void save(Transaction tx, RiskAssessment risk, String rawJson) {
        jdbc.sql("""
                INSERT INTO transactions (id, account_id, counterparty_id, amount, currency, country, device_id,
                                          occurred_at, risk_score, risk_level, raw_payload)
                VALUES (:id, :account, :counterparty, :amount, :currency, :country, :device,
                        :occurred, :score, :level, :payload)""")
                .param("id", Ids.toBytes(tx.id()))
                .param("account", tx.accountId())
                .param("counterparty", tx.counterpartyId())
                .param("amount", tx.amount())
                .param("currency", tx.currency())
                .param("country", tx.country())
                .param("device", tx.deviceId())
                .param("occurred", OffsetDateTime.ofInstant(tx.timestamp(), ZoneOffset.UTC))
                .param("score", risk.score())
                .param("level", risk.level().name())
                .param("payload", rawJson)
                .update();
    }
}
