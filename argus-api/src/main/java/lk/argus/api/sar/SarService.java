package lk.argus.api.sar;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.audit.AuditLog;
import lk.argus.api.audit.Canonical;
import lk.argus.api.copilot.CopilotUnavailableException;
import lk.argus.api.copilot.ModelGateway;
import lk.argus.api.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Drafts reports with Claude, and manages the analyst's review: edit, then approve. */
@Service
public class SarService {

    static final String SYSTEM_PROMPT = """
            You draft Suspicious Activity Reports (SARs) for a bank's financial-crime analysts. An analyst will \
            review and edit your draft before anything is filed.

            You receive an evidence package assembled by the Argus monitoring system. Write only from that \
            evidence. Do not add facts, names, dates, amounts, motives or legal conclusions that are not in it.

            Style: formal, factual, third person, past tense for observed events. Use words like "suspected", \
            "appears" and "consistent with" for inferences, and never state that a person committed fraud or a \
            crime. Quote account ids, device ids, amounts and dates exactly as given. Mention the currency with \
            every amount.

            Fill the fields as follows.
            - subject: one sentence naming the account under review and the suspected activity type.
            - narrative: three to six short paragraphs covering what was observed, when, the amounts involved, \
              how the account connects to others (shared devices, transfer loops), and how Argus detected it.
            - suspiciousIndicators: short bullet-style statements, each backed by the evidence.
            - recommendedActions: concrete next steps for the analyst, grounded in the policy passages supplied. \
              These are suggestions, not decisions.
            - policyReferences: policy passages that apply, as "Policy title: how it applies". Use only the \
              passages supplied. Leave empty if none apply.
            - dataGaps: what you could not establish from the evidence, such as customer identity, source of \
              funds or the purpose of the payments. Always list the important gaps.

            If similar past cases are supplied, mention them with their outcomes only when it helps the analyst. \
            If the evidence is thin, say so plainly in the narrative and in dataGaps.""";

    private static final int MAX_TEXT = 20_000, MAX_ITEMS = 50, MAX_ITEM = 2_000;

    private final SarEvidence evidence;
    private final ModelGateway gateway;
    private final SarRepository repo;
    private final JsonMapper json;
    private final AuditLog audit;

    public SarService(SarEvidence evidence, ModelGateway gateway, SarRepository repo, JsonMapper json, AuditLog audit) {
        this.audit = audit;
        this.evidence = evidence;
        this.gateway = gateway;
        this.repo = repo;
        this.json = json;
    }

    /** Gathers the evidence, asks the model for the written sections, and stores the result as a new draft version. */
    public SarDraft generate(UUID caseId) {
        SarFacts facts = evidence.gather(caseId);
        String prompt = "Evidence package (JSON):\n" + json.writeValueAsString(facts) + "\n\nDraft the report.";

        ModelGateway.Generated out = gateway.generateJson(SYSTEM_PROMPT, prompt, SarContent.SCHEMA);
        if (out.refused()) throw new CopilotUnavailableException(422, "The model declined to draft this report.", null);

        SarContent content;
        try {
            content = json.readValue(out.text(), SarContent.class);
        } catch (JacksonException e) {
            throw new CopilotUnavailableException(502, "The model returned a report in an unexpected format. Try again.", e);
        }
        if (content.narrative().isBlank()) {
            throw new CopilotUnavailableException(502, "The model returned an empty report. Try again.", null);
        }
        SarDraft draft = repo.create(caseId, facts, content, gateway.modelName(), out.inputTokens(), out.outputTokens());
        audit.record("SAR_GENERATED", "SAR", draft.id().toString(), fingerprints(draft, Map.of("caseId", caseId.toString(),
                "version", draft.version(), "model", draft.model())));
        return draft;
    }

    public List<SarDraft> forCase(UUID caseId) {
        return repo.forCase(caseId);
    }

    public SarDraft get(UUID id) {
        return repo.find(id).orElseThrow(() -> new ApiException(404, "No report draft with id " + id));
    }

    @Transactional
    public SarDraft edit(UUID id, SarContent content) {
        validate(content);
        SarDraft current = get(id);
        if (!"DRAFT".equals(current.status())) throw new ApiException(409, "An approved report can no longer be edited.");
        if (!repo.updateContent(id, content)) throw new ApiException(409, "An approved report can no longer be edited.");
        SarDraft saved = get(id);
        audit.record("SAR_EDITED", "SAR", id.toString(), fingerprints(saved, Map.of("version", saved.version())));
        return saved;
    }

    @Transactional
    public SarDraft approve(UUID id, String reviewer) {
        if (reviewer == null || reviewer.isBlank()) throw new IllegalArgumentException("reviewer name is required");
        if (reviewer.length() > 100) throw new IllegalArgumentException("reviewer name is too long");
        get(id);
        if (!repo.approve(id, reviewer.trim())) throw new ApiException(409, "This report is already approved.");
        SarDraft approved = get(id);
        audit.record("SAR_APPROVED", "SAR", id.toString(), fingerprints(approved, Map.of("version", approved.version(), "reviewer", reviewer.trim())));
        return approved;
    }

    /** The audit detail for a draft: the extra fields, plus fingerprints of what the report says right now. */
    private Map<String, Object> fingerprints(SarDraft d, Map<String, Object> extra) {
        var detail = new LinkedHashMap<String, Object>(extra);
        detail.put("contentSha256", Canonical.sha256(json, d.content()));
        detail.put("originalSha256", Canonical.sha256(json, d.originalContent()));
        detail.put("factsSha256", Canonical.sha256(json, d.facts()));
        return detail;
    }

    static void validate(SarContent c) {
        if (c.narrative().isBlank()) throw new IllegalArgumentException("narrative cannot be empty");
        if (c.subject().length() > MAX_TEXT || c.narrative().length() > MAX_TEXT) throw new IllegalArgumentException("text is too long");
        for (List<String> list : List.of(c.suspiciousIndicators(), c.recommendedActions(), c.policyReferences(), c.dataGaps())) {
            if (list.size() > MAX_ITEMS) throw new IllegalArgumentException("too many items in a list");
            if (list.stream().anyMatch(s -> s == null || s.length() > MAX_ITEM)) throw new IllegalArgumentException("a list item is empty or too long");
        }
    }
}
