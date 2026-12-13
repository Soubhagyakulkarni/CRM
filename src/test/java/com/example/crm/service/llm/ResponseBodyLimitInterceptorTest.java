package com.example.crm.service.llm;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class ResponseBodyLimitInterceptorTest {

    @Test
    void acceptsResponseAtTheConfiguredLimit() throws Exception {
        byte[] body = new byte[ResponseBodyLimitInterceptor.MAX_RESPONSE_BYTES];
        var response = new MockClientHttpResponse(body, HttpStatus.OK);
        var bounded = new ResponseBodyLimitInterceptor().intercept(
                mock(ClientHttpRequest.class),
                new byte[0],
                (request, requestBody) -> response);

        assertEquals(body.length, bounded.getBody().readAllBytes().length);
    }

    @Test
    void rejectsChunkedResponseLargerThanTheConfiguredLimit() throws Exception {
        byte[] body = new byte[ResponseBodyLimitInterceptor.MAX_RESPONSE_BYTES + 1];
        var response = new MockClientHttpResponse(body, HttpStatus.OK);
        var bounded = new ResponseBodyLimitInterceptor().intercept(
                mock(ClientHttpRequest.class),
                new byte[0],
                (request, requestBody) -> response);

        assertThrows(IOException.class, () -> bounded.getBody().readAllBytes());
    }

    @Test
    void rejectsOversizedContentLengthBeforeReadingTheBody() throws Exception {
        var response = new MockClientHttpResponse(
                "{}".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
        response.getHeaders().setContentLength(ResponseBodyLimitInterceptor.MAX_RESPONSE_BYTES + 1L);

        assertThrows(IOException.class, () -> new ResponseBodyLimitInterceptor().intercept(
                mock(ClientHttpRequest.class),
                new byte[0],
                (request, requestBody) -> response));
    }
}
