package lk.argus.api.copilot;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Talks to Claude through the Anthropic Java SDK. Credentials come from the environment
 * ({@code ANTHROPIC_API_KEY}, or a profile created with {@code ant auth login}); the client is created on first
 * use so the rest of Argus starts without them.
 */
@Component
public class ClaudeGateway implements ModelGateway {

    private final CopilotProperties props;
    private volatile AnthropicClient client;

    public ClaudeGateway(CopilotProperties props) {
        this.props = props;
    }

    @Override
    public String modelName() {
        return props.model();
    }

    @Override
    public ModelSession open(String systemPrompt, List<ModelSession.ToolSpec> tools) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(props.maxTokens())
                .system(systemPrompt)
                .outputConfig(BetaOutputConfig.builder()
                        .effort(BetaOutputConfig.Effort.of(props.effort()))
                        .build())
                // If a safety classifier declines the request, retry on a fallback model chosen by the API.
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault();
        for (ModelSession.ToolSpec t : tools) params.addTool(toBetaTool(t));
        return new ClaudeSession(client(), params);
    }

    @Override
    public Generated generateJson(String systemPrompt, String userMessage, Map<String, Object> schema) {
        Map<String, JsonValue> schemaProps = new LinkedHashMap<>();
        schema.forEach((k, v) -> schemaProps.put(k, JsonValue.from(v)));
        MessageCreateParams params = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(props.maxTokens())
                .system(systemPrompt)
                .addUserMessage(userMessage)
                .outputConfig(BetaOutputConfig.builder()
                        .effort(BetaOutputConfig.Effort.of(props.effort()))
                        .format(BetaJsonOutputFormat.builder()
                                .schema(BetaJsonOutputFormat.Schema.builder().additionalProperties(schemaProps).build())
                                .build())
                        .build())
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .build();
        BetaMessage message = create(client(), params);
        StringBuilder text = new StringBuilder();
        message.content().forEach(block -> block.text().ifPresent(t -> text.append(t.text())));
        boolean refused = message.stopReason().filter(BetaStopReason.REFUSAL::equals).isPresent();
        return new Generated(text.toString(), message.usage().inputTokens(), message.usage().outputTokens(), refused);
    }

    /** Calls Claude and turns SDK failures into errors the API can report. */
    static BetaMessage create(AnthropicClient client, MessageCreateParams params) {
        try {
            return client.beta().messages().create(params);
        } catch (UnauthorizedException e) {
            throw new CopilotUnavailableException(503, "Claude rejected the credentials. Set ANTHROPIC_API_KEY (or run `ant auth login`) and restart the API.", e);
        } catch (RateLimitException e) {
            throw new CopilotUnavailableException(429, "Claude is rate limiting requests. Try again shortly.", e);
        } catch (AnthropicServiceException e) {
            throw new CopilotUnavailableException(502, "Claude returned an error (HTTP " + e.statusCode() + ").", e);
        } catch (AnthropicException e) {
            throw new CopilotUnavailableException(502, "Could not reach Claude: " + e.getMessage(), e);
        }
    }

    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    try {
                        client = AnthropicOkHttpClient.builder().fromEnv()
                                .timeout(Duration.ofSeconds(props.timeoutSeconds())).build();
                    } catch (RuntimeException e) {
                        throw new CopilotUnavailableException(503,
                                "Claude credentials are not configured. Set ANTHROPIC_API_KEY (or run `ant auth login`) "
                                        + "and restart the API.", e);
                    }
                }
                c = client;
            }
        }
        return c;
    }

    private static BetaTool toBetaTool(ModelSession.ToolSpec t) {
        return BetaTool.builder()
                .name(t.name())
                .description(t.description())
                .inputSchema(BetaTool.InputSchema.builder()
                        .properties(JsonValue.from(t.properties()))
                        .required(t.required())
                        .build())
                .build();
    }

    /** Keeps the SDK's own message objects, so reasoning blocks are sent back exactly as received. */
    static final class ClaudeSession implements ModelSession {

        private final AnthropicClient client;
        private final MessageCreateParams.Builder params;

        ClaudeSession(AnthropicClient client, MessageCreateParams.Builder params) {
            this.client = client;
            this.params = params;
        }

        @Override
        public Turn send(String userMessage) {
            params.addUserMessage(userMessage);
            return call();
        }

        @Override
        public Turn sendToolResults(List<ToolResult> results) {
            List<BetaContentBlockParam> blocks = new ArrayList<>();
            for (ToolResult r : results) {
                blocks.add(BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                        .toolUseId(r.toolUseId()).content(r.content()).isError(r.error()).build()));
            }
            params.addUserMessageOfContentBlockParams(blocks);
            return call();
        }

        private Turn call() {
            BetaMessage message = create(client, params.build());
            params.addMessage(message); // replay the response unchanged on the next request

            StringBuilder text = new StringBuilder();
            List<ToolCall> calls = new ArrayList<>();
            message.content().forEach(block -> {
                block.text().ifPresent(t -> text.append(t.text()));
                block.toolUse().ifPresent(use -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> input = use._input().convert(Map.class);
                    calls.add(new ToolCall(use.id(), use.name(), input == null ? Map.of() : input));
                });
            });
            boolean refused = message.stopReason().filter(BetaStopReason.REFUSAL::equals).isPresent();
            return new Turn(text.toString(), List.copyOf(calls), refused,
                    message.usage().inputTokens(), message.usage().outputTokens());
        }
    }
}
