-- V4: AI Vector Search. 384-dimension embeddings (all-MiniLM-L6-v2) for case summaries and policy text.

ALTER TABLE fraud_cases ADD (
    resolution         VARCHAR2(20) CHECK (resolution IN ('CONFIRMED_FRAUD', 'FALSE_POSITIVE')),
    summary            VARCHAR2(2000),
    summary_embedding  VECTOR(384, FLOAT32),
    summary_stale      NUMBER(1) DEFAULT 1 NOT NULL
);

CREATE TABLE policy_documents (
    id          RAW(16)       DEFAULT SYS_GUID() PRIMARY KEY,
    title       VARCHAR2(200) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL
);

CREATE TABLE policy_chunks (
    id           RAW(16)        DEFAULT SYS_GUID() PRIMARY KEY,
    document_id  RAW(16)        NOT NULL REFERENCES policy_documents (id) ON DELETE CASCADE,
    chunk_no     NUMBER(5)      NOT NULL,
    content      VARCHAR2(4000) NOT NULL,
    embedding    VECTOR(384, FLOAT32) NOT NULL
);

CREATE INDEX ix_policy_chunks_doc ON policy_chunks (document_id, chunk_no);
