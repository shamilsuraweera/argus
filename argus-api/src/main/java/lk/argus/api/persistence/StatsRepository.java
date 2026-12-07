package lk.argus.api.persistence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StatsRepository {

    public record ScoreBucket(int from, int to, long count) {}

    private final JdbcClient jdbc;

    public StatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long transactions() {
        return jdbc.sql("SELECT COUNT(*) FROM transactions").query(Long.class).single();
    }

    public long flaggedTransactions() {
        return jdbc.sql("SELECT COUNT(*) FROM transactions WHERE risk_level <> 'LOW'").query(Long.class).single();
    }

    public long alerts() {
        return jdbc.sql("SELECT COUNT(*) FROM alerts").query(Long.class).single();
    }

    /** Every status appears, with 0 when empty, so charts keep a stable shape. */
    public Map<String, Long> casesByStatus() {
        Map<String, Long> out = new LinkedHashMap<>();
        CaseRepository.STATUSES.forEach(s -> out.put(s, 0L));
        jdbc.sql("SELECT status, COUNT(*) FROM fraud_cases GROUP BY status")
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2)))
                .list().forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    /** Alerts grouped into score bands 40-49 ... 90-100 (alerts only exist from score 40 up). */
    public List<ScoreBucket> alertsByScore() {
        Map<Integer, Long> found = new LinkedHashMap<>();
        jdbc.sql("SELECT LEAST(TRUNC(score / 10) * 10, 90) AS band, COUNT(*) FROM alerts GROUP BY LEAST(TRUNC(score / 10) * 10, 90)")
                .query((rs, i) -> Map.entry(rs.getInt(1), rs.getLong(2))).list().forEach(e -> found.put(e.getKey(), e.getValue()));
        return java.util.stream.IntStream.iterate(40, b -> b + 10).limit(6)
                .mapToObj(b -> new ScoreBucket(b, b == 90 ? 100 : b + 9, found.getOrDefault(b, 0L))).toList();
    }
}
