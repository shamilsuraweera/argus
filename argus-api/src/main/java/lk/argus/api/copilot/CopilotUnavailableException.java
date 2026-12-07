package lk.argus.api.copilot;

/** The copilot cannot answer right now (no credentials, rate limited, model error). */
public class CopilotUnavailableException extends RuntimeException {

    private final int status;

    public CopilotUnavailableException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
