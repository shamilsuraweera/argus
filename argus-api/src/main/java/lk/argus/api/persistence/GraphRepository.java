package lk.argus.api.persistence;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL/PGQ queries over ARGUS_GRAPH. */
@Repository
public class GraphRepository {

    /** Two accounts that used the same device. */
    public record DeviceLink(String accountA, String accountB, String deviceId) {}

    /** A closed loop of transfers, e.g. [A, B, C] means A to B to C to A. */
    public record TransferCycle(List<String> accounts) {}

    public record DeviceEdge(String accountId, String deviceId, int txCount) {}

    public record TransferEdge(String from, String to, int count, java.math.BigDecimal total) {}

    private final JdbcClient jdbc;

    public GraphRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<DeviceLink> deviceLinks() {
        return jdbc.sql("""
                SELECT acct_a, acct_b, device FROM GRAPH_TABLE (argus_graph
                    MATCH (a1 IS accounts) -[IS uses_device]-> (d IS devices) <-[IS uses_device]- (a2 IS accounts)
                    WHERE a1.account_id < a2.account_id
                    COLUMNS (a1.account_id AS acct_a, a2.account_id AS acct_b, d.device_id AS device))""")
                .query((rs, i) -> new DeviceLink(rs.getString(1), rs.getString(2), rs.getString(3))).list();
    }

    /** Transfer loops of length 2 and 3 (each loop reported once, starting at its smallest account id). */
    public List<TransferCycle> transferCycles() {
        List<TransferCycle> out = new java.util.ArrayList<>();
        out.addAll(jdbc.sql("""
                SELECT acct_a, acct_b FROM GRAPH_TABLE (argus_graph
                    MATCH (a IS accounts) -[IS transfers_to]-> (b IS accounts) -[IS transfers_to]-> (a)
                    WHERE a.account_id < b.account_id
                    COLUMNS (a.account_id AS acct_a, b.account_id AS acct_b))""")
                .query((rs, i) -> new TransferCycle(List.of(rs.getString(1), rs.getString(2)))).list());
        out.addAll(jdbc.sql("""
                SELECT acct_a, acct_b, acct_c FROM GRAPH_TABLE (argus_graph
                    MATCH (a IS accounts) -[IS transfers_to]-> (b IS accounts) -[IS transfers_to]-> (c IS accounts) -[IS transfers_to]-> (a)
                    WHERE a.account_id < b.account_id AND a.account_id < c.account_id
                    COLUMNS (a.account_id AS acct_a, b.account_id AS acct_b, c.account_id AS acct_c))""")
                .query((rs, i) -> new TransferCycle(List.of(rs.getString(1), rs.getString(2), rs.getString(3)))).list());
        return out;
    }

    /** Alert count and top score per account, for ranking rings. */
    public Map<String, int[]> alertStats() {
        return jdbc.sql("""
                SELECT t.account_id, COUNT(*) AS n, MAX(a.score) AS top
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id GROUP BY t.account_id""")
                .query((rs, i) -> Map.entry(rs.getString(1), new int[] {rs.getInt(2), rs.getInt(3)}))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public Map<String, UUID> activeCases() {
        return jdbc.sql("SELECT account_id, id FROM fraud_cases WHERE status <> 'CLOSED' AND account_id IS NOT NULL")
                .query((rs, i) -> Map.entry(rs.getString(1), Ids.fromBytes(rs.getBytes(2))))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (x, y) -> x));
    }

    /** Account-to-device edges for the given accounts. */
    public List<DeviceEdge> deviceEdges(java.util.Collection<String> accountIds) {
        if (accountIds.isEmpty()) return List.of();
        return jdbc.sql("SELECT account_id, device_id, tx_count FROM account_devices WHERE account_id IN (:ids)")
                .param("ids", accountIds)
                .query((rs, i) -> new DeviceEdge(rs.getString(1), rs.getString(2), rs.getInt(3))).list();
    }

    /** Transfers where both ends are in the given set of accounts. */
    public List<TransferEdge> transferEdgesAmong(java.util.Collection<String> accountIds) {
        if (accountIds.isEmpty()) return List.of();
        return jdbc.sql("""
                SELECT account_id, counterparty_id, transfer_count, total_amount FROM account_transfers
                WHERE account_id IN (:ids) AND counterparty_id IN (:ids) AND account_id <> counterparty_id""")
                .param("ids", accountIds)
                .query((rs, i) -> new TransferEdge(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getBigDecimal(4))).list();
    }

    public Map<String, String> countries(java.util.Collection<String> accountIds) {
        if (accountIds.isEmpty()) return Map.of();
        return jdbc.sql("SELECT account_id, country FROM accounts WHERE account_id IN (:ids) AND country IS NOT NULL")
                .param("ids", accountIds)
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getString(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (x, y) -> x));
    }
}
