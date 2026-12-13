package com.example.crm.service.llm;

import com.example.crm.config.OpenAiProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;

/**
 * OpenAI Chat Completions implementation with bounded retries and HTTP timeouts.
 */
@Component
public class OpenAiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmClient.class);
    private static final long MAX_RETRY_BASE_DELAY_MILLIS = 1000L;
    private static final int TOO_MANY_REQUESTS_STATUS = 429;
    private static final int SERVER_ERROR_STATUS_START = 500;
    private static final String SYSTEM_MESSAGE =
            "Follow the user's response schema exactly. Return only a JSON object, without Markdown.";

    private final RestTemplate restTemplate;
    private final OpenAiProperties properties;

    /**
     * Creates the client with configured connect and read timeouts.
     *
     * @param builder Spring's RestTemplate builder
     * @param properties OpenAI settings
     */
    public OpenAiLlmClient(RestTemplateBuilder builder, OpenAiProperties properties) {
        this.restTemplate = builder
                .connectTimeout(properties.getConnectTimeout())
                .readTimeout(properties.getReadTimeout())
                .additionalInterceptors(new ResponseBodyLimitInterceptor())
                .build();
        this.properties = properties;
    }

    /**
     * Completes the supplied prompt, retrying only transient provider or network failures.
     *
     * @param prompt prompt text
     * @return the model's text content
     * @throws IllegalArgumentException when {@code prompt} is blank
     * @throws LlmClientException when configuration is missing, the response is invalid, or retries are exhausted
     */
    @Override
    public String complete(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt must not be blank.");
        }
        HttpEntity<ChatCompletionRequest> entity = buildRequestEntity(prompt);
        return executeWithRetry(entity);
    }

    private HttpEntity<ChatCompletionRequest> buildRequestEntity(String prompt) {
        String apiKey = properties.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new LlmClientException("OPENAI_API_KEY is not configured.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(apiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ChatCompletionRequest request = new ChatCompletionRequest(
                properties.getModel(),
                properties.getMaxCompletionTokens(),
                List.of(
                        new ChatMessage("system", SYSTEM_MESSAGE),
                        new ChatMessage("user", prompt)),
                new ResponseFormat("json_object"));
        return new HttpEntity<>(request, headers);
    }

    private String executeWithRetry(HttpEntity<ChatCompletionRequest> entity) {
        int maxAttempts = properties.getMaxAttempts();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return sendRequest(entity);
            } catch (HttpStatusCodeException exception) {
                if (!isRetryableStatus(exception)) {
                    throw new LlmClientException(
                            "OpenAI API request failed with HTTP status "
                                    + exception.getStatusCode().value() + ".",
                            exception);
                }
                handleTransientFailure(
                        attempt,
                        maxAttempts,
                        "OpenAI returned a transient HTTP error; retry {}/{}.",
                        "OpenAI API request failed with HTTP status " + exception.getStatusCode().value() + ".",
                        exception);
            } catch (ResourceAccessException exception) {
                if (ResponseBodyLimitInterceptor.isResponseTooLarge(exception)) {
                    throw new LlmClientException(
                            "OpenAI response exceeded the configured size limit.", exception);
                }
                handleTransientFailure(
                        attempt,
                        maxAttempts,
                        "OpenAI request had a transient network failure; retry {}/{}.",
                        "OpenAI request timed out or could not connect.",
                        exception);
            } catch (RestClientException exception) {
                throw new LlmClientException("OpenAI response could not be read.", exception);
            }
        }
        throw new LlmClientException("OpenAI request failed after the configured attempts.");
    }

    private void handleTransientFailure(
            int attempt,
            int maxAttempts,
            String logPattern,
            String exhaustedMessage,
            Exception exception) {
        if (attempt == maxAttempts) {
            throw new LlmClientException(exhaustedMessage, exception);
        }
        log.warn(logPattern, attempt, maxAttempts);
        pauseBeforeRetry(attempt);
    }

    private String sendRequest(HttpEntity<ChatCompletionRequest> entity) {
        ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                properties.getEndpoint(), entity, JsonNode.class);
        JsonNode body = response.getBody();
        JsonNode content = body == null
                ? null
                : body.path("choices").path(0).path("message").path("content");

        if (content == null || !content.isTextual() || content.asText().isBlank()) {
            throw new LlmClientException("OpenAI response did not contain text content.");
        }
        return content.asText();
    }

    private boolean isRetryableStatus(HttpStatusCodeException exception) {
        int status = exception.getStatusCode().value();
        return status == TOO_MANY_REQUESTS_STATUS || status >= SERVER_ERROR_STATUS_START;
    }

    private void pauseBeforeRetry(int attempt) {
        long baseDelay = Math.min(properties.getRetryDelay().toMillis(), MAX_RETRY_BASE_DELAY_MILLIS);
        try {
            Thread.sleep(baseDelay * attempt);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LlmClientException("OpenAI retry was interrupted.", exception);
        }
    }

    /**
     * Request body expected by the OpenAI Chat Completions endpoint.
     *
     * @param model configured model name
     * @param maxCompletionTokens hard cap on generated completion size
     * @param messages system and user messages
     * @param responseFormat requests JSON object output
     */
    public record ChatCompletionRequest(
            String model,
            @JsonProperty("max_completion_tokens") int maxCompletionTokens,
            List<ChatMessage> messages,
            @JsonProperty("response_format") ResponseFormat responseFormat) {
    }

    /**
     * A role-tagged OpenAI chat message.
     *
     * @param role message role
     * @param content message text
     */
    public record ChatMessage(String role, String content) {
    }

    /**
     * JSON output mode requested from OpenAI.
     *
     * @param type response format type
     */
    public record ResponseFormat(String type) {
    }
}
