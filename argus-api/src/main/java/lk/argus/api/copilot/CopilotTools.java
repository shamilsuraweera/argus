package lk.argus.api.copilot;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.copilot.ModelSession.ToolSpec;
import lk.argus.api.graph.RingService;
import lk.argus.api.persistence.AlertRepository;
import lk.argus.api.persistence.CaseRepository;
import lk.argus.api.persistence.VectorRepository;
import lk.argus.api.vector.CaseSummaryService;
import lk.argus.api.vector.Embedder;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The evidence the copilot can look at. Every tool is read-only and returns JSON, so answers can only
 * be built from data that exists in Argus.
 */
@Component
public class CopilotTools {

    private static final int MAX_ALERTS_PER_CASE = 10;

    private final CaseRepository cases;
    private final AlertRepository alerts;
    private final RingService rings;
    private final VectorRepository vectors;
    private final CaseSummaryService summaries;
    private final Embedder embedder;
    private final JsonMapper json;

    public CopilotTools(CaseRepository cases, AlertRepository alerts, RingService rings, VectorRepository vectors,
                        CaseSummaryService summaries, Embedder embedder, JsonMapper json) {
        this.cases = cases;
        this.alerts = alerts;
        this.rings = rings;
        this.vectors = vectors;
        this.summaries = summaries;
        this.embedder = embedder;
        this.json = json;
    }

    public List<ToolSpec> specs() {
        return List.of(
                new ToolSpec("list_cases",
                        "List fraud cases, riskiest first. Use this to find case ids or to see what is open.",
                        Map.of("status", Map.of("type", "string",
                                        "description", "Optional filter: OPEN, INVESTIGATING, ESCALATED or CLOSED"),
                                "limit", Map.of("type", "integer", "description", "Max cases to return (default 10)")),
                        List.of()),
                new ToolSpec("get_case",
                        "Get one case with its account, status, resolution and the alerts that triggered it, including "
                                + "the rules that fired and the risk score of each.",
                        Map.of("case_id", Map.of("type", "string", "description", "The case id (UUID)")),
                        List.of("case_id")),
                new ToolSpec("get_ring",
                        "Find the fraud ring an account belongs to: the accounts linked to it through a shared device "
                                + "or a loop of transfers, the devices involved and the active cases on those accounts. "
                                + "Returns found=false when the account is in no ring.",
                        Map.of("account_id", Map.of("type", "string", "description", "The account id, e.g. ACC-R1-2")),
                        List.of("account_id")),
                new ToolSpec("similar_cases",
                        "Find past cases that look like a given case, with how they ended (CONFIRMED_FRAUD or "
                                + "FALSE_POSITIVE when resolved). Use this to answer 'have we seen this before?'.",
                        Map.of("case_id", Map.of("type", "string", "description", "The case id (UUID)"),
                                "resolved_only", Map.of("type", "boolean",
                                        "description", "Only return cases that have a recorded outcome")),
                        List.of("case_id")),
                new ToolSpec("search_policies",
                        "Search the compliance policy documents for passages relevant to a question. Returns the "
                                + "document title and passage text. Always use this before saying what policy requires.",
                        Map.of("query", Map.of("type", "string", "description", "What to look up, in plain language")),
                        List.of("query")));
    }

    /** Runs a tool. Bad input throws {@link IllegalArgumentException}, which is reported to the model as an error. */
    public String run(String name, Map<String, Object> input) {
        Object result = switch (name) {
            case "list_cases" -> listCases(input);
            case "get_case" -> getCase(uuid(input, "case_id"));
            case "get_ring" -> getRing(text(input, "account_id"));
            case "similar_cases" -> similarCases(uuid(input, "case_id"), Boolean.TRUE.equals(input.get("resolved_only")));
            case "search_policies" -> searchPolicies(text(input, "query"));
            default -> throw new IllegalArgumentException("unknown tool: " + name);
        };
        return json.writeValueAsString(result);
    }

    private Object listCases(Map<String, Object> in) {
        String status = in.get("status") == null ? null : in.get("status").toString().toUpperCase();
        if (status != null && !CaseRepository.STATUSES.contains(status)) {
            throw new IllegalArgumentException("status must be one of " + CaseRepository.STATUSES);
        }
        int limit = in.get("limit") instanceof Number n ? Math.clamp(n.intValue(), 1, 25) : 10;
        return cases.list(status, limit);
    }

    private Object getCase(UUID id) {
        var c = cases.find(id).orElseThrow(() -> new IllegalArgumentException("no case with id " + id));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("case", c);
        var all = alerts.forCase(id);
        out.put("alerts", all.stream().limit(MAX_ALERTS_PER_CASE).toList());
        if (all.size() > MAX_ALERTS_PER_CASE) out.put("note", "showing " + MAX_ALERTS_PER_CASE + " of " + all.size() + " alerts");
        return out;
    }

    private Object getRing(String accountId) {
        return rings.ringOf(accountId, 3)
                .<Object>map(r -> r)
                .orElse(Map.of("found", false, "account_id", accountId));
    }

    private Object similarCases(UUID id, boolean resolvedOnly) {
        if (cases.find(id).isEmpty()) throw new IllegalArgumentException("no case with id " + id);
        summaries.ensureFresh(id);
        return vectors.similarToCase(id, 5, resolvedOnly);
    }

    private Object searchPolicies(String query) {
        return vectors.searchPolicies(Embedder.literal(embedder.embed(query)), 3);
    }

    private static String text(Map<String, Object> in, String key) {
        Object v = in.get(key);
        if (v == null || v.toString().isBlank()) throw new IllegalArgumentException(key + " is required");
        return v.toString().trim();
    }

    private static UUID uuid(Map<String, Object> in, String key) {
        try {
            return UUID.fromString(text(in, key));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + " must be a valid UUID taken from list_cases or get_case");
        }
    }
}
