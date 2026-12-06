-- Argus core schema (Oracle Database 26ai / Free).
-- Runs once on first container start, as SYS inside FREEPDB1; objects are created in the ARGUS schema.
ALTER SESSION SET CURRENT_SCHEMA = argus;

CREATE TABLE accounts (
    account_id   VARCHAR2(40)  PRIMARY KEY,
    holder_name  VARCHAR2(200),
    country      VARCHAR2(2),
    created_at   TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE TABLE transactions (
    id               RAW(16)       DEFAULT SYS_GUID() PRIMARY KEY,
    account_id       VARCHAR2(40)  NOT NULL REFERENCES accounts (account_id),
    counterparty_id  VARCHAR2(40),
    amount           NUMBER(18,2)  NOT NULL CHECK (amount > 0),
    currency         VARCHAR2(3)   NOT NULL,
    country          VARCHAR2(2),
    device_id        VARCHAR2(60),
    occurred_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    risk_score       NUMBER(3),
    risk_level       VARCHAR2(6),
    raw_payload      JSON
);

CREATE INDEX ix_tx_account_time ON transactions (account_id, occurred_at);
CREATE INDEX ix_tx_device       ON transactions (device_id);

CREATE TABLE alerts (
    id             RAW(16)      DEFAULT SYS_GUID() PRIMARY KEY,
    transaction_id RAW(16)      NOT NULL REFERENCES transactions (id),
    score          NUMBER(3)    NOT NULL,
    reasons        JSON,
    created_at     TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE TABLE fraud_cases (
    id          RAW(16)       DEFAULT SYS_GUID() PRIMARY KEY,
    title       VARCHAR2(200) NOT NULL,
    status      VARCHAR2(20)  DEFAULT 'OPEN' NOT NULL
                CHECK (status IN ('OPEN','INVESTIGATING','ESCALATED','CLOSED')),
    assignee    VARCHAR2(100),
    opened_at   TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    closed_at   TIMESTAMP WITH TIME ZONE
);

ALTER TABLE alerts ADD (case_id RAW(16) REFERENCES fraud_cases (id));
