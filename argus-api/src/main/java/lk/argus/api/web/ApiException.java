package lk.argus.api.web;

/** An error with a specific HTTP status, reported to the client as {"error": message}. */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
