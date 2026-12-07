package lk.argus.api.copilot;

import java.util.List;
import java.util.Map;

/** Creates model sessions. The Claude implementation is the only one wired in; tests supply a fake. */
public interface ModelGateway {

    ModelSession open(String systemPrompt, List<ModelSession.ToolSpec> tools);

    /** The model's raw JSON text plus usage, from a single request constrained to a JSON schema. */
    record Generated(String text, long inputTokens, long outputTokens, boolean refused) {}

    /** One request, no tools: the model answers with JSON that matches {@code schema}. */
    default Generated generateJson(String systemPrompt, String userMessage, Map<String, Object> schema) {
        throw new UnsupportedOperationException("This gateway does not support structured generation");
    }

    String modelName();
}
