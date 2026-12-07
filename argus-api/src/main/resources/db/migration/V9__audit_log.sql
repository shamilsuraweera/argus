-- V9: tamper-evident audit log.
--
-- Two independent protections:
--  1. audit_log is an Oracle BLOCKCHAIN TABLE. The database itself refuses UPDATE, DELETE, TRUNCATE and ALTER on it, and
--     chains every row to the one before with SHA2-512 (checked with DBMS_BLOCKCHAIN_TABLE.VERIFY_ROWS).
--  2. Argus adds its own chain over each entry (prev_mac -> entry_mac), as an HMAC when ARGUS_AUDIT_KEY is set. The key is
--     not in the database, so someone with full database access cannot rebuild a believable log. audit_head holds the
--     latest link; it is only a convenience, verification never trusts it.
--
-- NO DROP UNTIL 0 DAYS IDLE lets the table be dropped, so a development database can be reset. For production run
--   ALTER TABLE audit_log NO DROP UNTIL 365 DAYS IDLE;
-- NO DELETE LOCKED means rows can never be deleted.

DROP TABLE security_events PURGE;

CREATE BLOCKCHAIN TABLE audit_log (
    id           RAW(16)       DEFAULT SYS_GUID() NOT NULL,
    seq          NUMBER(19)    NOT NULL,
    occurred_at  TIMESTAMP(6)  NOT NULL,           -- UTC
    actor        VARCHAR2(100),
    action       VARCHAR2(40)  NOT NULL,
    target_type  VARCHAR2(30),
    target_id    VARCHAR2(64),
    detail       VARCHAR2(2000),                   -- JSON text, exactly as hashed
    remote_addr  VARCHAR2(64),
    prev_mac     VARCHAR2(64)  NOT NULL,
    entry_mac    VARCHAR2(64)  NOT NULL,
    mac_alg      VARCHAR2(12)  NOT NULL,
    CONSTRAINT pk_audit_log PRIMARY KEY (id),
    CONSTRAINT uq_audit_log_seq UNIQUE (seq)
)
NO DROP UNTIL 0 DAYS IDLE
NO DELETE LOCKED
HASHING USING "SHA2_512" VERSION "v1";

CREATE INDEX ix_audit_log_target ON audit_log (target_type, target_id);
CREATE INDEX ix_audit_log_action ON audit_log (action, seq);

CREATE TABLE audit_head (
    id        NUMBER(1)     PRIMARY KEY CHECK (id = 1),
    last_seq  NUMBER(19)    NOT NULL,
    last_mac  VARCHAR2(64)  NOT NULL
);

INSERT INTO audit_head (id, last_seq, last_mac) VALUES (1, 0, RPAD('0', 64, '0'));
