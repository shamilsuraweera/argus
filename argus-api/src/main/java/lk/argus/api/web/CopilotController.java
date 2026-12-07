package lk.argus.api.web;

import java.util.Map;
import java.util.UUID;
import lk.argus.api.copilot.CopilotService;
import lk.argus.api.copilot.CopilotService.Reply;
import lk.argus.api.copilot.CopilotUnavailableException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/copilot")
public class CopilotController {

    private final CopilotService copilot;

    public CopilotController(CopilotService copilot) {
        this.copilot = copilot;
    }

    /** Body: {"message": "...", "conversationId": "optional, to continue a chat", "caseId": "optional"}. */
    @PostMapping("/chat")
    public Reply chat(@RequestBody Map<String, String> body) {
        String caseId = body.get("caseId");
        UUID case_ = null;
        if (caseId != null && !caseId.isBlank()) {
            try {
                case_ = UUID.fromString(caseId);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("caseId must be a UUID");
            }
        }
        return copilot.chat(body.get("conversationId"), body.get("message"), case_);
    }

    @ExceptionHandler(CopilotUnavailableException.class)
    public ResponseEntity<Map<String, String>> unavailable(CopilotUnavailableException e) {
        return ResponseEntity.status(HttpStatusCode.valueOf(e.status())).body(Map.of("error", e.getMessage()));
    }
}
