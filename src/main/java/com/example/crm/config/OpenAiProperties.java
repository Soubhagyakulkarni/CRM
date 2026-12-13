package com.example.crm.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;
import java.time.Duration;

/**
 * Configuration for the OpenAI chat-completions client.
 */
@Validated
@ConfigurationProperties(prefix = "crm.ai.openai")
public class OpenAiProperties {

    private String apiKey = "";

    @NotNull
    private URI endpoint = URI.create("https://api.openai.com/v1/chat/completions");

    @NotBlank
    private String model = "gpt-4o-mini";

    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(3);

    @NotNull
    private Duration readTimeout = Duration.ofSeconds(30);

    @NotNull
    private Duration retryDelay = Duration.ofMillis(400);

    @Min(1)
    @Max(5)
    private int maxAttempts = 3;

    @Min(1)
    @Max(4096)
    private int maxCompletionTokens = 800;

    private boolean externalProcessingEnabled;

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public URI getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(URI endpoint) {
        this.endpoint = endpoint;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    public Duration getRetryDelay() {
        return retryDelay;
    }

    public void setRetryDelay(Duration retryDelay) {
        this.retryDelay = retryDelay;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public int getMaxCompletionTokens() {
        return maxCompletionTokens;
    }

    public void setMaxCompletionTokens(int maxCompletionTokens) {
        this.maxCompletionTokens = maxCompletionTokens;
    }

    public boolean isExternalProcessingEnabled() {
        return externalProcessingEnabled;
    }

    public void setExternalProcessingEnabled(boolean externalProcessingEnabled) {
        this.externalProcessingEnabled = externalProcessingEnabled;
    }

    /**
     * Validates that configured network timeouts and retry delays are positive.
     *
     * @return true when all durations are positive
     */
    @AssertTrue(message = "AI timeouts and retry delay must be positive")
    public boolean isTimingConfigurationValid() {
        return isPositive(connectTimeout) && isPositive(readTimeout) && isPositive(retryDelay);
    }

    private boolean isPositive(Duration value) {
        return value != null && !value.isZero() && !value.isNegative();
    }
}
