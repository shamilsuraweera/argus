package lk.argus.api.sar;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Renders a draft as a Markdown document the analyst can download. */
public final class SarMarkdown {

    private SarMarkdown() {}

    public static String render(SarDraft d) {
        SarFacts f = d.facts();
        SarContent c = d.content();
        StringBuilder sb = new StringBuilder();
        sb.append("# Suspicious Activity Report: ").append(d.status().equals("APPROVED") ? "APPROVED" : "DRAFT")
                .append(" v").append(d.version()).append("\n\n");
        if (!d.status().equals("APPROVED")) {
            sb.append("> Draft prepared with AI assistance from Argus data. An analyst must review and edit it before filing.\n\n");
        }

        sb.append("## Case\n\n")
                .append("- **Case:** ").append(f.caseTitle()).append("\n")
                .append("- **Account:** ").append(f.accountId()).append("\n")
                .append("- **Case status:** ").append(f.caseStatus()).append("\n")
                .append("- **Alerts:** ").append(f.alertCount()).append(" (highest risk score ").append(f.topScore()).append(")\n")
                .append("- **Flagged transactions:** ").append(f.transactionCount()).append("\n")
                .append("- **Total flagged:** ").append(money(f.totalByCurrency())).append("\n")
                .append("- **Activity period:** ").append(f.firstActivity()).append(" to ").append(f.lastActivity()).append("\n");
        if (f.ring() != null) {
            sb.append("- **Linked accounts:** ").append(f.ring().size()).append(" (").append(String.join(", ", f.ring().accounts())).append(")\n");
            if (!f.ring().sharedDevices().isEmpty()) sb.append("- **Shared devices:** ").append(String.join(", ", f.ring().sharedDevices())).append("\n");
        }
        sb.append("\n## Subject\n\n").append(c.subject()).append("\n\n");
        sb.append("## Narrative\n\n").append(c.narrative().strip()).append("\n\n");
        list(sb, "Suspicious indicators", c.suspiciousIndicators());
        list(sb, "Recommended actions", c.recommendedActions());
        list(sb, "Policy references", c.policyReferences());
        list(sb, "Data gaps and uncertainties", c.dataGaps());

        sb.append("## Transactions behind the alerts\n\n");
        sb.append("| Date | Amount | Country | Counterparty | Device | Score |\n|---|---:|---|---|---|---:|\n");
        for (SarFacts.TxLine t : f.transactions()) {
            sb.append("| ").append(t.at()).append(" | ").append(t.amount().toPlainString()).append(' ').append(t.currency())
                    .append(" | ").append(nz(t.country())).append(" | ").append(nz(t.counterparty()))
                    .append(" | ").append(nz(t.device())).append(" | ").append(t.score()).append(" |\n");
        }
        if (f.transactionCount() > f.transactions().size()) {
            sb.append("\n_Showing the ").append(f.transactions().size()).append(" largest of ").append(f.transactionCount()).append(" flagged transactions._\n");
        }

        sb.append("\n---\n\n");
        sb.append("Drafted by ").append(nz(d.model())).append(" on ").append(d.createdAt()).append(d.edited() ? "; edited by an analyst" : "; not edited").append(".\n");
        if (d.approvedAt() != null) sb.append("Approved by ").append(d.approvedBy()).append(" on ").append(d.approvedAt()).append(".\n");
        return sb.toString();
    }

    private static void list(StringBuilder sb, String title, List<String> items) {
        sb.append("## ").append(title).append("\n\n");
        if (items.isEmpty()) sb.append("None recorded.\n");
        else items.forEach(i -> sb.append("- ").append(i).append("\n"));
        sb.append("\n");
    }

    private static String money(Map<String, BigDecimal> byCurrency) {
        return byCurrency.isEmpty() ? "none" : String.join(", ", byCurrency.entrySet().stream()
                .map(e -> e.getValue().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + " " + e.getKey()).toList());
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
