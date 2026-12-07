-- V8: approximate nearest-neighbour indexes for vector search.
-- IVF (inverted file) partitions the vectors around centroids and scans only the closest partitions, so a query reads a
-- fraction of the table instead of all of it. It lives on disk and needs no extra memory; the in-memory HNSW index would
-- need the database's vector pool (VECTOR_MEMORY_SIZE), which is off by default.
-- TARGET ACCURACY is the share of the true nearest neighbours a query should find; queries can override it.
CREATE VECTOR INDEX ix_cases_summary_vec ON fraud_cases (summary_embedding)
    ORGANIZATION NEIGHBOR PARTITIONS DISTANCE COSINE WITH TARGET ACCURACY 95;

CREATE VECTOR INDEX ix_policy_chunks_vec ON policy_chunks (embedding)
    ORGANIZATION NEIGHBOR PARTITIONS DISTANCE COSINE WITH TARGET ACCURACY 95;
