-- V7: users with roles, a security event log, and who asked each copilot question.
CREATE TABLE app_users (
    id                   RAW(16)        DEFAULT SYS_GUID() PRIMARY KEY,
    username             VARCHAR2(60)   NOT NULL,
    display_name         VARCHAR2(100)  NOT NULL,
    password_hash        VARCHAR2(100)  NOT NULL,
    role                 VARCHAR2(20)   NOT NULL CHECK (role IN ('VIEWER', 'ANALYST', 'MANAGER', 'ADMIN')),
    enabled              NUMBER(1)      DEFAULT 1 NOT NULL,
    created_at           TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    last_login_at        TIMESTAMP WITH TIME ZONE,
    password_changed_at  TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT uq_app_users_username UNIQUE (username)
);

CREATE TABLE security_events (
    id           RAW(16)        DEFAULT SYS_GUID() PRIMARY KEY,
    event_type   VARCHAR2(30)   NOT NULL,
    username     VARCHAR2(100),
    detail       VARCHAR2(500),
    remote_addr  VARCHAR2(64),
    created_at   TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE INDEX ix_security_events_time ON security_events (created_at);

ALTER TABLE copilot_audit ADD (username VARCHAR2(60));
