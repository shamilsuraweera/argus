-- V6: Suspicious Activity Report drafts. The model's original text is kept beside the analyst's edited
-- text, so a reviewer can always see what the AI wrote and what a person changed.
CREATE TABLE sar_drafts (
    id                RAW(16)      DEFAULT SYS_GUID() PRIMARY KEY,
    case_id           RAW(16)      NOT NULL REFERENCES fraud_cases (id),
    version           NUMBER(5)    NOT NULL,
    status            VARCHAR2(12) DEFAULT 'DRAFT' NOT NULL CHECK (status IN ('DRAFT', 'APPROVED')),
    facts             JSON         NOT NULL,
    content           JSON         NOT NULL,
    original_content  JSON         NOT NULL,
    model             VARCHAR2(60),
    input_tokens      NUMBER(10),
    output_tokens     NUMBER(10),
    created_at        TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    updated_at        TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    approved_at       TIMESTAMP WITH TIME ZONE,
    approved_by       VARCHAR2(100),
    CONSTRAINT uq_sar_case_version UNIQUE (case_id, version)
);
