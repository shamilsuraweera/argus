package lk.argus.api.web;

import java.util.Map;
import lk.argus.api.copilot.CopilotUnavailableException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> badRequest(IllegalArgumentException e) {
        return Map.of("error", e.getMessage());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> duplicate(DuplicateKeyException e) {
        return Map.of("error", "transaction id already exists");
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> api(ApiException e) {
        return ResponseEntity.status(HttpStatusCode.valueOf(e.status())).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(CopilotUnavailableException.class)
    public ResponseEntity<Map<String, String>> modelUnavailable(CopilotUnavailableException e) {
        return ResponseEntity.status(HttpStatusCode.valueOf(e.status())).body(Map.of("error", e.getMessage()));
    }
}
