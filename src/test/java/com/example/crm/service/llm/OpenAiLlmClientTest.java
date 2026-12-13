package com.example.crm.service.llm;

import com.example.crm.config.OpenAiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests OpenAI request parsing and bounded retry behavior without network calls.
 */
class OpenAiLlmClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void retriesTransientNetworkFailureAndReturnsText() throws Exception {
        OpenAiProperties properties = configuredProperties();
        RestTemplate restTemplate = mock(RestTemplate.class);
        RestTemplateBuilder builder = mock(RestTemplateBuilder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(restTemplate);
        OpenAiLlmClient client = new OpenAiLlmClient(builder, properties);
        JsonNode response = objectMapper.readTree("""
                {"choices":[{"message":{"content":"{\\"score\\":70}"}}]}
                """);

        when(restTemplate.postForEntity(
                eq(properties.getEndpoint()),
                any(HttpEntity.class),
                eq(JsonNode.class)))
                .thenThrow(new ResourceAccessException("temporary timeout"))
                .thenReturn(ResponseEntity.ok(response));

        String result = client.complete("Analyze these notes.");

        assertEquals("{\"score\":70}", result);
        verify(restTemplate, times(2)).postForEntity(
                eq(properties.getEndpoint()),
                any(HttpEntity.class),
                eq(JsonNode.class));
    }

    @Test
    void doesNotRetryNonRetryableClientErrors() {
        OpenAiProperties properties = configuredProperties();
        RestTemplate restTemplate = mock(RestTemplate.class);
        RestTemplateBuilder builder = mock(RestTemplateBuilder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(restTemplate);
        OpenAiLlmClient client = new OpenAiLlmClient(builder, properties);
        HttpClientErrorException badRequest = HttpClientErrorException.create(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                HttpHeaders.EMPTY,
                new byte[0],
                StandardCharsets.UTF_8);

        when(restTemplate.postForEntity(
                eq(properties.getEndpoint()),
                any(HttpEntity.class),
                eq(JsonNode.class)))
                .thenThrow(badRequest);

        assertThrows(LlmClientException.class, () -> client.complete("Analyze these notes."));
        verify(restTemplate, times(1)).postForEntity(
                eq(properties.getEndpoint()),
                any(HttpEntity.class),
                eq(JsonNode.class));
    }

    private OpenAiProperties configuredProperties() {
        OpenAiProperties properties = new OpenAiProperties();
        properties.setApiKey(UUID.randomUUID().toString());
        properties.setRetryDelay(java.time.Duration.ofMillis(1));
        return properties;
    }
}
