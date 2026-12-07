package lk.argus.api.persistence;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Oracle AI Vector Search: stores embeddings and ranks by VECTOR_DISTANCE (cosine). */
@Repository
public class VectorRepository {

    public record SimilarCase(UUID id, String title, String status, String resolution, String accountId,
                              double similarity, String summary) {}

    public record PolicyHit(UUID documentId, String title, int chunkNo, double similarity, String content) {}

    public record CaseFacts(String accountId, int alerts, int topScore, java.math.BigDecimal totalAmount) {}

    private final JdbcClient jdbc;
    private final VectorProperties vector;

    public VectorRepository(JdbcClient jdbc, VectorProperties vector) {
        this.jdbc = jdbc;
        this.vector = vector;
    }

    /** The row limit for a nearest-neighbour query: indexed and approximate, or an exact scan. */
    static String fetch(boolean approximate, int targetAccuracy) {
        return approximate ? "FETCH APPROX FIRST :n ROWS ONLY WITH TARGET ACCURACY " + targetAccuracy : "FETCH FIRST :n ROWS ONLY";
    }

    // ---- case summaries --------------------------------------------------------------------

    public List<UUID> staleCases(int limit) {
        return jdbc.sql("SELECT id FROM fraud_cases WHERE summary_stale = 1 FETCH FIRST :n ROWS ONLY")
                .param("n", limit).query((rs, i) -> Ids.fromBytes(rs.getBytes(1))).list();
    }

    public boolean isStale(UUID caseId) {
        return jdbc.sql("SELECT summary_stale FROM fraud_cases WHERE id = :id")
                .param("id", Ids.toBytes(caseId)).query(Integer.class).optional().map(v -> v == 1).orElse(false);
    }

    public java.util.Optional<CaseFacts> caseFacts(UUID caseId) {
        return jdbc.sql("""
                SELECT c.account_id, COUNT(a.id) AS n, NVL(MAX(a.score), 0) AS top, NVL(SUM(t.amount), 0) AS total
                FROM fraud_cases c
                LEFT JOIN alerts a ON a.case_id = c.id
                LEFT JOIN transactions t ON t.id = a.transaction_id
                WHERE c.id = :id GROUP BY c.account_id""")
                .param("id", Ids.toBytes(caseId))
                .query((rs, i) -> new CaseFacts(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getBigDecimal(4)))
                .optional();
    }

    /** How many alerts each rule contributed to the case, most frequent first. */
    public Map<String, Integer> ruleCounts(UUID caseId) {
        return jdbc.sql("""
                SELECT jt.rule_name, COUNT(*) AS n
                FROM alerts a, JSON_TABLE(a.reasons, '$[*]' COLUMNS (rule_name VARCHAR2(40) PATH '$.rule')) jt
                WHERE a.case_id = :id GROUP BY jt.rule_name ORDER BY n DESC, jt.rule_name""")
                .param("id", Ids.toBytes(caseId))
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getInt(2))).list().stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (x, y) -> x,
                        java.util.LinkedHashMap::new));
    }

    public Map<String, Integer> countryCounts(UUID caseId) {
        return jdbc.sql("""
                SELECT NVL(t.country, '??'), COUNT(*) AS n
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id
                WHERE a.case_id = :id GROUP BY t.country ORDER BY n DESC""")
                .param("id", Ids.toBytes(caseId))
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getInt(2))).list().stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (x, y) -> x,
                        java.util.LinkedHashMap::new));
    }

    /** Stores the summary and embedding, and clears the stale flag only if no new alert arrived meanwhile. */
    public boolean saveSummary(UUID caseId, String summary, String vectorLiteral, int alertsSeen) {
        return jdbc.sql("""
                UPDATE fraud_cases
                SET summary = :summary, summary_embedding = TO_VECTOR(:v, 384, FLOAT32), summary_stale = 0
                WHERE id = :id AND (SELECT COUNT(*) FROM alerts WHERE case_id = :id) = :n""")
                .param("summary", summary).param("v", vectorLiteral)
                .param("id", Ids.toBytes(caseId)).param("n", alertsSeen).update() > 0;
    }

    /**
     * Cases closest in meaning to the given one. Uses the vector index to find candidates, then drops the case itself and
     * applies the outcome filter. If that leaves fewer rows than asked for (a filter can discard most candidates), it
     * repeats as an exact scan so a result is never short because of the index.
     */
    public List<SimilarCase> similarToCase(UUID caseId, int limit, boolean resolvedOnly) {
        if (vector.approximate()) {
            int candidates = Math.min(500, (resolvedOnly ? limit * 5 : limit) + 1);
            List<SimilarCase> found = similarToCase(caseId, limit, candidates, resolvedOnly, true);
            if (found.size() >= limit) return found;
        }
        return similarToCase(caseId, limit, Integer.MAX_VALUE, resolvedOnly, false);
    }

    private List<SimilarCase> similarToCase(UUID caseId, int limit, int candidates, boolean resolvedOnly, boolean approximate) {
        return jdbc.sql("""
                SELECT c.id, c.title, c.status, c.resolution, c.account_id, c.summary, 1 - n.dist AS similarity
                FROM (SELECT id, VECTOR_DISTANCE(summary_embedding,
                                  (SELECT summary_embedding FROM fraud_cases WHERE id = :id), COSINE) AS dist
                      FROM fraud_cases WHERE summary_embedding IS NOT NULL
                      ORDER BY VECTOR_DISTANCE(summary_embedding,
                                  (SELECT summary_embedding FROM fraud_cases WHERE id = :id), COSINE)
                      """ + fetch(approximate, vector.targetAccuracy()).replace(":n", ":k") + """
                     ) n
                JOIN fraud_cases c ON c.id = n.id
                WHERE c.id <> :id AND (:resolvedOnly = 0 OR c.resolution IS NOT NULL)
                ORDER BY n.dist
                FETCH FIRST :n ROWS ONLY""")
                .param("id", Ids.toBytes(caseId)).param("k", candidates).param("n", limit)
                .param("resolvedOnly", resolvedOnly ? 1 : 0)
                .query(this::mapCase).list();
    }

    public List<SimilarCase> searchCases(String vectorLiteral, int limit) {
        return jdbc.sql("""
                SELECT c.id, c.title, c.status, c.resolution, c.account_id, c.summary,
                       1 - VECTOR_DISTANCE(c.summary_embedding, TO_VECTOR(:v, 384, FLOAT32), COSINE) AS similarity
                FROM fraud_cases c WHERE c.summary_embedding IS NOT NULL
                ORDER BY VECTOR_DISTANCE(c.summary_embedding, TO_VECTOR(:v, 384, FLOAT32), COSINE)
                """ + fetch(vector.approximate(), vector.targetAccuracy()))
                .param("v", vectorLiteral).param("n", limit).query(this::mapCase).list();
    }

    private SimilarCase mapCase(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new SimilarCase(Ids.fromBytes(rs.getBytes("id")), rs.getString("title"), rs.getString("status"),
                rs.getString("resolution"), rs.getString("account_id"), rs.getDouble("similarity"), rs.getString("summary"));
    }

    // ---- policies --------------------------------------------------------------------------

    public UUID createPolicy(String title) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO policy_documents (id, title) VALUES (:id, :title)")
                .param("id", Ids.toBytes(id)).param("title", title).update();
        return id;
    }

    public void addChunk(UUID documentId, int chunkNo, String content, String vectorLiteral) {
        jdbc.sql("""
                INSERT INTO policy_chunks (document_id, chunk_no, content, embedding)
                VALUES (:doc, :no, :content, TO_VECTOR(:v, 384, FLOAT32))""")
                .param("doc", Ids.toBytes(documentId)).param("no", chunkNo)
                .param("content", content).param("v", vectorLiteral).update();
    }

    public long policyCount() {
        return jdbc.sql("SELECT COUNT(*) FROM policy_documents").query(Long.class).single();
    }

    public record PolicyDoc(UUID id, String title, int chunks) {}

    public List<PolicyDoc> policies() {
        return jdbc.sql("""
                SELECT d.id, d.title, COUNT(c.id) FROM policy_documents d
                LEFT JOIN policy_chunks c ON c.document_id = d.id GROUP BY d.id, d.title, d.created_at
                ORDER BY d.created_at DESC""")
                .query((rs, i) -> new PolicyDoc(Ids.fromBytes(rs.getBytes(1)), rs.getString(2), rs.getInt(3))).list();
    }

    public boolean deletePolicy(UUID id) {
        return jdbc.sql("DELETE FROM policy_documents WHERE id = :id").param("id", Ids.toBytes(id)).update() > 0;
    }

    public List<PolicyHit> searchPolicies(String vectorLiteral, int limit) {
        return jdbc.sql("""
                SELECT d.id, d.title, n.chunk_no, n.content, 1 - n.dist AS similarity
                FROM (SELECT document_id, chunk_no, content, VECTOR_DISTANCE(embedding, TO_VECTOR(:v, 384, FLOAT32), COSINE) AS dist
                      FROM policy_chunks
                      ORDER BY VECTOR_DISTANCE(embedding, TO_VECTOR(:v, 384, FLOAT32), COSINE)
                      """ + fetch(vector.approximate(), vector.targetAccuracy()) + """
                     ) n JOIN policy_documents d ON d.id = n.document_id
                ORDER BY n.dist""")
                .param("v", vectorLiteral).param("n", limit)
                .query((rs, i) -> new PolicyHit(Ids.fromBytes(rs.getBytes(1)), rs.getString(2), rs.getInt(3),
                        rs.getDouble(5), rs.getString(4))).list();
    }
}
