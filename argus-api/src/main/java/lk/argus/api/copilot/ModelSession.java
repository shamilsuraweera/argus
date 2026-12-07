package lk.argus.api.copilot;

import java.util.List;
import java.util.Map;

/**
 * One conversation with a model that can call tools. Implementations keep the provider's own message
 * history (including reasoning blocks) so it can be replayed unchanged on each request.
 */
public interface ModelSession {

    /** A tool the model asked us to run. */
    record ToolCall(String id, String name, Map<String, Object> input) {}

    /** What running a tool produced. {@code error} tells the model the call failed. */
    record ToolResult(String toolUseId, String content, boolean error) {}

    /** One model response: text, any tool calls, and token usage. */
    record Turn(String text, List<ToolCall> toolCalls, boolean refused, long inputTokens, long outputTokens) {}

    /** A tool the model may call. {@code properties} is the JSON-schema "properties" object. */
    record ToolSpec(String name, String description, Map<String, Object> properties, List<String> required) {}

    Turn send(String userMessage);

    Turn sendToolResults(List<ToolResult> results);
}
