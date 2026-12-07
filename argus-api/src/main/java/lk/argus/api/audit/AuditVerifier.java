package lk.argus.api.audit;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import lk.argus.api.persistence.AuditRepository;
import lk.argus.api.sar.SarDraft;
import lk.argus.api.sar.SarIntegrity;
import lk.argus.api.sar.SarRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Re-checks the whole audit log from scratch. It trusts nothing it is told: every hash is recomputed, the chain is
 * walked from the first entry, Oracle verifies its own chain, and records elsewhere that the log vouches for
 * (copilot questions) are compared against what the log says they were.
 */
@Service
public class AuditVerifier {

    public record Problem(String severity, Long seq, String kind, String message) {}

    public record Verification(boolean ok, long entries, long firstSeq, long lastSeq, String headMac, boolean keyed,
                               long unverifiableEntries, Long oracleRowsVerified, List<Problem> problems, Instant checkedAt) {}

    public record Anchor(long seq, String mac, Instant at, String alg) {}

    private final AuditLog audit;
    private final JdbcClient jdbc;
    private final DataSource dataSource;
    private final AuditRepository copilotAudit;
    private final JsonMapper json;
    private final SarRepository sars;
    private final SarIntegrity sarIntegrity;

    public AuditVerifier(AuditLog audit, JdbcClient jdbc, DataSource dataSource, AuditRepository copilotAudit, JsonMapper json,
                         SarRepository sars, SarIntegrity sarIntegrity) {
        this.sars = sars;
        this.sarIntegrity = sarIntegrity;
        this.audit = audit;
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.copilotAudit = copilotAudit;
        this.json = json;
    }

    /** The latest link of the chain. Store it somewhere the database cannot reach: it later proves nothing was cut off the end. */
    public Anchor anchor() {
        AuditEntry last = audit.latest();
        return last == null ? new Anchor(0, AuditChain.GENESIS, Instant.now(), AuditChain.algorithm(audit.key()))
                : new Anchor(last.seq(), last.entryMac(), last.occurredAt(), last.macAlg());
    }

    /** @param anchorSeq optional: a previously saved anchor, to prove the log still contains that entry unchanged */
    public Verification verify(Long anchorSeq, String anchorMac) {
        List<Problem> problems = new ArrayList<>();
        long[] counts = new long[4]; // entries, firstSeq, lastSeq, unverifiable
        String[] last = {AuditChain.GENESIS, null};
        long[] expected = {1};
        Instant[] firstAt = {null};
        boolean[] anchorFound = {false};

        try (var rows = jdbc.sql(AuditLog.SELECT + " ORDER BY seq").query(AuditLog::map).stream()) {
            rows.forEach(e -> {
                if (counts[0]++ == 0) { counts[1] = e.seq(); firstAt[0] = e.occurredAt(); }
                counts[2] = e.seq();
                if (e.seq() != expected[0]) {
                    problems.add(new Problem("ERROR", e.seq(), "GAP", "Entries " + expected[0] + " to " + (e.seq() - 1) + " are missing."));
                }
                if (!e.prevMac().equals(last[0])) {
                    problems.add(new Problem("ERROR", e.seq(), "CHAIN_BROKEN", "This entry does not follow the entry before it."));
                }
                if (audit.needsMissingKey(e)) counts[3]++;
                else if (!audit.checkMac(e)) {
                    problems.add(new Problem("ERROR", e.seq(), "MODIFIED", "The entry's contents do not match its hash."));
                }
                if (anchorSeq != null && e.seq() == anchorSeq) {
                    anchorFound[0] = true;
                    if (!e.entryMac().equals(anchorMac)) {
                        problems.add(new Problem("ERROR", e.seq(), "ANCHOR_MISMATCH", "The saved anchor does not match this entry: the log was rewritten."));
                    }
                }
                last[0] = e.entryMac();
                last[1] = e.entryMac();
                expected[0] = e.seq() + 1;
            });
        }
        if (anchorSeq != null && !anchorFound[0]) {
            problems.add(new Problem("ERROR", anchorSeq, "TRUNCATED", "The saved anchor (entry " + anchorSeq + ") is not in the log: entries were removed."));
        }
        if (counts[3] > 0) {
            problems.add(new Problem("WARN", null, "NO_KEY", counts[3] + " entries are HMAC-protected but ARGUS_AUDIT_KEY is not set, so their hashes could not be checked."));
        }

        var head = jdbc.sql("SELECT last_seq, last_mac FROM audit_head WHERE id = 1").query((rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)}).optional();
        if (head.isEmpty()) problems.add(new Problem("ERROR", null, "HEAD_MISSING", "The chain's head record is missing."));
        else if ((Long) head.get()[0] != counts[2] || (counts[0] > 0 && !head.get()[1].equals(last[1]))) {
            problems.add(new Problem("ERROR", null, "HEAD_MISMATCH", "The log's latest entry does not match the chain head: entries were removed or replaced."));
        }

        Long oracleRows = oracleVerify(problems);
        crossCheckCopilot(problems);
        crossCheckApprovedReports(problems, firstAt[0]);

        boolean ok = problems.stream().noneMatch(p -> p.severity().equals("ERROR"));
        return new Verification(ok, counts[0], counts[1], counts[2], head.map(h -> (String) h[1]).orElse(null), audit.keyed(),
                counts[3], oracleRows, problems, Instant.now());
    }

    /** Asks the database to verify its own hash chain over the table. */
    private Long oracleVerify(List<Problem> problems) {
        try (Connection c = dataSource.getConnection(); CallableStatement s = c.prepareCall(
                "BEGIN DBMS_BLOCKCHAIN_TABLE.VERIFY_ROWS(schema_name => SYS_CONTEXT('USERENV','CURRENT_SCHEMA'), table_name => 'AUDIT_LOG', number_of_rows_verified => ?); END;")) {
            s.registerOutParameter(1, Types.NUMERIC);
            s.execute();
            return s.getLong(1);
        } catch (SQLException e) {
            problems.add(new Problem("ERROR", null, "ORACLE_CHAIN", "Oracle's own verification failed: " + firstLine(e.getMessage())));
            return null;
        }
    }

    /**
     * Copilot questions and answers live in a table that ordinary SQL can change. The log holds a fingerprint of each,
     * so an edited or removed answer shows up here.
     */
    private void crossCheckCopilot(List<Problem> problems) {
        var seen = new java.util.HashSet<String>();
        try (var rows = jdbc.sql(AuditLog.SELECT + " WHERE action = 'COPILOT_QUESTION' ORDER BY seq").query(AuditLog::map).stream()) {
            rows.forEach(e -> {
                JsonNode d = e.detail() == null ? null : json.readTree(e.detail());
                String rowId = d == null ? null : d.path("copilotAuditId").asString(null);
                if (rowId == null) return;
                seen.add(rowId);
                var row = copilotAudit.fingerprint(java.util.UUID.fromString(rowId));
                if (row.isEmpty()) problems.add(new Problem("ERROR", e.seq(), "COPILOT_RECORD_MISSING", "The copilot record this entry vouches for has been removed."));
                else if (!row.get().question().equals(d.path("questionSha256").asString()) || !row.get().answer().equals(d.path("answerSha256").asString())) {
                    problems.add(new Problem("ERROR", e.seq(), "COPILOT_RECORD_MODIFIED", "A copilot question or answer was changed after it was logged."));
                }
            });
        }
        long unlogged = copilotAudit.allIds().stream().filter(id -> !seen.contains(id.toString())).count();
        if (unlogged > 0) {
            problems.add(new Problem("WARN", null, "COPILOT_UNLOGGED", unlogged + " copilot records have no audit-log entry (written before the log existed, or inserted directly)."));
        }
    }

    /** An approved report is a signed-off record, so each one must still say what the log says was approved. */
    private void crossCheckApprovedReports(List<Problem> problems, Instant logStart) {
        int preAudit = 0;
        for (SarDraft d : sars.approved()) {
            var r = sarIntegrity.check(d);
            if (r.state() == SarIntegrity.State.UNAUDITED && logStart != null && d.approvedAt() != null && d.approvedAt().isBefore(logStart)) {
                preAudit++;
            } else if (r.state() != SarIntegrity.State.VERIFIED) {
                problems.add(new Problem("ERROR", r.auditSeq(), "SAR_" + r.state(), "Approved report " + d.id() + " (" + d.facts().accountId() + " v" + d.version() + "): " + r.message()));
            }
        }
        if (preAudit > 0) {
            problems.add(new Problem("WARN", null, "SAR_PRE_AUDIT", preAudit + " approved report(s) predate the audit log, so they cannot be checked."));
        }
    }

    private static String firstLine(String s) { return s == null ? "" : s.lines().findFirst().orElse(""); }
}
