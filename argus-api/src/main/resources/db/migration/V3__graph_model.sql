-- V3: graph model for ring detection. Accounts and devices are vertices; account-device usage and
-- account-to-account transfers are edges. Exposed to SQL/PGQ (GRAPH_TABLE) as ARGUS_GRAPH.

-- Counterparties become real accounts so transfer edges have both endpoints.
INSERT INTO accounts (account_id)
SELECT DISTINCT t.counterparty_id FROM transactions t
WHERE t.counterparty_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM accounts a WHERE a.account_id = t.counterparty_id);

CREATE TABLE devices (
    device_id   VARCHAR2(60) PRIMARY KEY,
    first_seen  TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

INSERT INTO devices (device_id) SELECT DISTINCT device_id FROM transactions WHERE device_id IS NOT NULL;

CREATE TABLE account_devices (
    account_id  VARCHAR2(40) NOT NULL REFERENCES accounts (account_id),
    device_id   VARCHAR2(60) NOT NULL REFERENCES devices (device_id),
    tx_count    NUMBER       DEFAULT 1 NOT NULL,
    last_seen   TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (account_id, device_id)
);

INSERT INTO account_devices (account_id, device_id, tx_count, last_seen)
SELECT account_id, device_id, COUNT(*), MAX(occurred_at)
FROM transactions WHERE device_id IS NOT NULL GROUP BY account_id, device_id;

CREATE TABLE account_transfers (
    account_id       VARCHAR2(40)  NOT NULL REFERENCES accounts (account_id),
    counterparty_id  VARCHAR2(40)  NOT NULL REFERENCES accounts (account_id),
    transfer_count   NUMBER        DEFAULT 1 NOT NULL,
    total_amount     NUMBER(18,2)  NOT NULL,
    last_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (account_id, counterparty_id)
);

INSERT INTO account_transfers (account_id, counterparty_id, transfer_count, total_amount, last_at)
SELECT account_id, counterparty_id, COUNT(*), SUM(amount), MAX(occurred_at)
FROM transactions WHERE counterparty_id IS NOT NULL GROUP BY account_id, counterparty_id;

CREATE INDEX ix_account_devices_device ON account_devices (device_id);
CREATE INDEX ix_account_transfers_cp   ON account_transfers (counterparty_id);

CREATE PROPERTY GRAPH argus_graph
    VERTEX TABLES (
        accounts KEY (account_id) LABEL accounts PROPERTIES (account_id, country),
        devices  KEY (device_id)  LABEL devices  PROPERTIES (device_id)
    )
    EDGE TABLES (
        account_devices
            KEY (account_id, device_id)
            SOURCE KEY (account_id) REFERENCES accounts (account_id)
            DESTINATION KEY (device_id) REFERENCES devices (device_id)
            LABEL uses_device PROPERTIES (tx_count, last_seen),
        account_transfers
            KEY (account_id, counterparty_id)
            SOURCE KEY (account_id) REFERENCES accounts (account_id)
            DESTINATION KEY (counterparty_id) REFERENCES accounts (account_id)
            LABEL transfers_to PROPERTIES (transfer_count, total_amount, last_at)
    );
