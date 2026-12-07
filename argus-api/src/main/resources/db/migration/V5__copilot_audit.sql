-- V5: audit trail for the investigator copilot. One row per question, with the evidence it pulled.
CREATE TABLE copilot_audit (
    id               RAW(16)       DEFAULT SYS_GUID() PRIMARY KEY,
    conversation_id  VARCHAR2(64)  NOT NULL,
    case_id          RAW(16),
    question         VARCHAR2(4000) NOT NULL,
    answer           CLOB,
    tool_calls       JSON,
    model            VARCHAR2(60),
    input_tokens     NUMBER(10),
    output_tokens    NUMBER(10),
    outcome          VARCHAR2(20)  NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE INDEX ix_copilot_audit_conv ON copilot_audit (conversation_id, created_at);
