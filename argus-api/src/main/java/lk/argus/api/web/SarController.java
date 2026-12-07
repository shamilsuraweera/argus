package lk.argus.api.web;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lk.argus.api.auth.CurrentUser;
import lk.argus.api.sar.SarContent;
import lk.argus.api.sar.SarDraft;
import lk.argus.api.sar.SarIntegrity;
import lk.argus.api.sar.SarMarkdown;
import lk.argus.api.sar.SarService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SarController {

    private final SarService sar;
    private final SarIntegrity integrity;

    public SarController(SarService sar, SarIntegrity integrity) {
        this.sar = sar;
        this.integrity = integrity;
    }

    /** Drafts a new report version for the case with Claude. Takes tens of seconds. */
    @PostMapping("/api/cases/{caseId}/sar")
    public SarDraft generate(@PathVariable UUID caseId) {
        return sar.generate(caseId);
    }

    @GetMapping("/api/cases/{caseId}/sar")
    public List<SarDraft> forCase(@PathVariable UUID caseId) {
        return sar.forCase(caseId);
    }

    @GetMapping("/api/sar/{id}")
    public SarDraft get(@PathVariable UUID id) {
        return sar.get(id);
    }

    /** Replaces the written sections with the analyst's edits. Only drafts can be edited. */
    @PutMapping("/api/sar/{id}")
    public SarDraft edit(@PathVariable UUID id, @RequestBody SarContent content) {
        return sar.edit(id, content);
    }

    /** Signed by the person who is signed in (managers and administrators). Approved reports are locked. */
    @PostMapping("/api/sar/{id}/approve")
    public SarDraft approve(@PathVariable UUID id) {
        return sar.approve(id, CurrentUser.require().signature());
    }

    /** Does the report still match what the audit log recorded for it? */
    @GetMapping("/api/sar/{id}/integrity")
    public SarIntegrity.Result integrity(@PathVariable UUID id) {
        return integrity.check(sar.get(id));
    }

    @GetMapping("/api/sar/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID id) {
        SarDraft d = sar.get(id);
        String name = "sar-" + d.facts().accountId() + "-v" + d.version() + ".md";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(SarMarkdown.render(d).getBytes(StandardCharsets.UTF_8));
    }
}
