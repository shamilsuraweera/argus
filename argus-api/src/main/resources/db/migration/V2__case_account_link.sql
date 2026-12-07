-- V2: cases belong to an account (one open case per account), plus lookup indexes.
ALTER TABLE fraud_cases ADD (account_id VARCHAR2(40) REFERENCES accounts (account_id));

CREATE INDEX ix_cases_account_status ON fraud_cases (account_id, status);
CREATE INDEX ix_alerts_case          ON alerts (case_id);
CREATE INDEX ix_alerts_tx            ON alerts (transaction_id);
