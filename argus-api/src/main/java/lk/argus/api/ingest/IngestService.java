package lk.argus.api.ingest;

import java.util.UUID;
import lk.argus.api.persistence.AlertRepository;
import lk.argus.api.persistence.CaseRepository;
import lk.argus.api.persistence.TransactionRepository;
import lk.argus.api.scoring.ScoringService;
import lk.argus.common.RiskAssessment;
import lk.argus.common.RiskLevel;
import lk.argus.common.Transaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Score, store, and escalate. MEDIUM and HIGH scores raise an alert; HIGH alerts are grouped
 * into one active case per account.
 */
@Service
public class IngestService {

    public record IngestResult(RiskAssessment assessment, UUID alertId, UUID caseId) {}

    private final ScoringService scoring;
    private final TransactionRepository transactions;
    private final AlertRepository alerts;
    private final CaseRepository cases;
    private final JsonMapper json;

    public IngestService(ScoringService scoring, TransactionRepository transactions,
                         AlertRepository alerts, CaseRepository cases, JsonMapper json) {
        this.scoring = scoring;
        this.transactions = transactions;
        this.alerts = alerts;
        this.cases = cases;
        this.json = json;
    }

    @Transactional
    public IngestResult ingest(Transaction tx) {
        RiskAssessment risk = scoring.score(tx);

        transactions.ensureAndLockAccount(tx.accountId(), tx.country(), tx.counterpartyId());
        transactions.save(tx, risk, json.writeValueAsString(tx));
        transactions.recordGraph(tx);

        if (risk.level() == RiskLevel.LOW) return new IngestResult(risk, null, null);

        UUID caseId = null;
        if (risk.level() == RiskLevel.HIGH) {
            caseId = cases.findActiveCase(tx.accountId()).orElseGet(() -> cases.open(tx.accountId()));
        }
        UUID alertId = UUID.randomUUID();
        alerts.save(alertId, tx.id(), risk.score(), json.writeValueAsString(risk.hits()), caseId);
        if (caseId != null) cases.markStale(caseId);
        return new IngestResult(risk, alertId, caseId);
    }
}
