package lk.argus.api.graph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import lk.argus.api.persistence.GraphRepository;
import lk.argus.api.persistence.GraphRepository.DeviceLink;
import lk.argus.api.persistence.GraphRepository.TransferCycle;
import org.springframework.stereotype.Service;

/**
 * Finds fraud rings: groups of accounts tied together by a hub device (used by 3+ accounts) or by loops of transfers.
 * The graph queries run in Oracle (SQL/PGQ); grouping the matches into rings happens here.
 */
@Service
public class RingService {

    public record Ring(String id, int size, List<String> accounts, List<String> sharedDevices,
                       List<List<String>> transferCycles, int alertCount, int maxScore, List<UUID> activeCaseIds) {}

    /** A device only counts as a ring hub when at least this many accounts use it. Two accounts sharing one is noise. */
    static final int MIN_ACCOUNTS_PER_HUB_DEVICE = 3;

    public record GraphNode(String id, String type, String label, String country, int alertCount, int maxScore, UUID caseId) {}

    public record GraphEdge(String source, String target, String kind, int count, java.math.BigDecimal total) {}

    public record GraphView(String ringId, List<GraphNode> nodes, List<GraphEdge> edges) {}

    private final GraphRepository graph;

    public RingService(GraphRepository graph) {
        this.graph = graph;
    }

    public List<Ring> detect(int minSize) {
        return build(graph.deviceLinks(), graph.transferCycles(), graph.alertStats(), graph.activeCases(), minSize);
    }

    public Optional<Ring> ringOf(String accountId, int minSize) {
        return detect(minSize).stream().filter(r -> r.accounts().contains(accountId)).findFirst();
    }

    /**
     * The drawable graph of the ring an account belongs to: member accounts, hub devices (used by 3+ ring
     * accounts), and the transfers between members.
     */
    public Optional<GraphView> graphOf(String accountId) {
        Optional<Ring> found = ringOf(accountId, 3);
        if (found.isEmpty()) return Optional.empty();
        Ring ring = found.get();
        Map<String, int[]> stats = graph.alertStats();
        Map<String, UUID> active = graph.activeCases();
        Map<String, String> countries = graph.countries(ring.accounts());

        List<GraphNode> nodes = new ArrayList<>();
        for (String a : ring.accounts()) {
            int[] st = stats.getOrDefault(a, new int[] {0, 0});
            nodes.add(new GraphNode(a, "account", a, countries.get(a), st[0], st[1], active.get(a)));
        }
        List<GraphEdge> edges = new ArrayList<>();
        for (String device : ring.sharedDevices()) nodes.add(new GraphNode(device, "device", device, null, 0, 0, null));
        for (var e : graph.deviceEdges(ring.accounts())) {
            if (ring.sharedDevices().contains(e.deviceId())) {
                edges.add(new GraphEdge(e.accountId(), e.deviceId(), "uses_device", e.txCount(), null));
            }
        }
        for (var e : graph.transferEdgesAmong(ring.accounts())) {
            edges.add(new GraphEdge(e.from(), e.to(), "transfers_to", e.count(), e.total()));
        }
        return Optional.of(new GraphView(ring.id(), nodes, edges));
    }

    /** Pure grouping logic, separated from the database for testing. */
    static List<Ring> build(List<DeviceLink> links, List<TransferCycle> cycles,
                            Map<String, int[]> alertStats, Map<String, UUID> activeCases, int minSize) {
        Map<String, TreeSet<String>> byDevice = new TreeMap<>();
        for (DeviceLink l : links) {
            byDevice.computeIfAbsent(l.deviceId(), k -> new TreeSet<>()).add(l.accountA());
            byDevice.get(l.deviceId()).add(l.accountB());
        }
        Map<String, TreeSet<String>> hubs = new TreeMap<>();
        byDevice.forEach((device, accounts) -> {
            if (accounts.size() >= MIN_ACCOUNTS_PER_HUB_DEVICE) hubs.put(device, accounts);
        });

        Map<String, String> parent = new HashMap<>();
        hubs.values().forEach(accounts -> accounts.forEach(a -> union(parent, accounts.first(), a)));
        for (TransferCycle c : cycles) {
            for (int i = 1; i < c.accounts().size(); i++) union(parent, c.accounts().get(0), c.accounts().get(i));
        }

        Map<String, TreeSet<String>> members = new TreeMap<>();
        for (String account : new ArrayList<>(parent.keySet())) {
            members.computeIfAbsent(find(parent, account), k -> new TreeSet<>()).add(account);
        }

        List<Ring> rings = new ArrayList<>();
        for (TreeSet<String> accounts : members.values()) {
            if (accounts.size() < minSize) continue;
            TreeSet<String> devices = new TreeSet<>();
            hubs.forEach((device, hubAccounts) -> { if (accounts.contains(hubAccounts.first())) devices.add(device); });
            List<List<String>> loops = cycles.stream()
                    .filter(c -> accounts.contains(c.accounts().get(0))).map(TransferCycle::accounts).toList();
            int alerts = 0, top = 0;
            List<UUID> caseIds = new ArrayList<>();
            for (String a : accounts) {
                int[] st = alertStats.get(a);
                if (st != null) { alerts += st[0]; top = Math.max(top, st[1]); }
                UUID c = activeCases.get(a);
                if (c != null && !caseIds.contains(c)) caseIds.add(c);
            }
            rings.add(new Ring("ring-" + accounts.first(), accounts.size(), List.copyOf(accounts),
                    List.copyOf(devices), loops, alerts, top, caseIds));
        }
        rings.sort(Comparator.comparingInt(Ring::size).reversed().thenComparing(Comparator.comparingInt(Ring::alertCount).reversed()));
        return rings;
    }

    private static void union(Map<String, String> parent, String a, String b) {
        parent.putIfAbsent(a, a);
        parent.putIfAbsent(b, b);
        String ra = find(parent, a), rb = find(parent, b);
        if (!ra.equals(rb)) parent.put(ra, rb);
    }

    private static String find(Map<String, String> parent, String x) {
        while (!parent.get(x).equals(x)) {
            parent.put(x, parent.get(parent.get(x)));
            x = parent.get(x);
        }
        return x;
    }
}
