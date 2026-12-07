package lk.argus.api.web;

import lk.argus.api.ingest.IngestService;
import lk.argus.api.ingest.IngestService.IngestResult;
import lk.argus.common.Transaction;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final IngestService ingest;

    public TransactionController(IngestService ingest) {
        this.ingest = ingest;
    }

    @PostMapping
    public IngestResult ingest(@RequestBody Transaction tx) {
        return ingest.ingest(tx);
    }
}
