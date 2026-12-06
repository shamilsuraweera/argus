package lk.argus.api.web;

import lk.argus.api.scoring.ScoringService;
import lk.argus.common.RiskAssessment;
import lk.argus.common.Transaction;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final ScoringService scoring;

    public TransactionController(ScoringService scoring) {
        this.scoring = scoring;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    public RiskAssessment ingest(@RequestBody Transaction tx) {
        return scoring.score(tx);
    }
}
