package lk.argus.api.copilot;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("argus.copilot")
public record CopilotProperties(String model, String effort, int maxToolRounds, long maxTokens, long timeoutSeconds) {}
