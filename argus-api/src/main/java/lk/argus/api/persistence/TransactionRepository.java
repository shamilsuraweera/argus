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

    /** Creates the account if it is new, and locks its row so work on one account is serialized. */
    public void ensureAndLockAccount(String accountId, String country) {
        try {
            jdbc.sql("""
                    MERGE INTO accounts a USING (SELECT :id AS account_id FROM dual) s
                    ON (a.account_id = s.account_id)
                    WHEN NOT MATCHED THEN INSERT (account_id, country) VALUES (s.account_id, :country)""")
                    .param("id", accountId).param("country", country).update();
        } catch (DuplicateKeyException raced) {
            // another request created the same account concurrently; that is fine
        }
        jdbc.sql("SELECT account_id FROM accounts WHERE account_id = :id FOR UPDATE")
                .param("id", accountId).query().singleValue();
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
