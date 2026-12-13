package com.example.crm.service.llm;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Prevents an unexpectedly large provider response from being buffered or parsed.
 */
final class ResponseBodyLimitInterceptor implements ClientHttpRequestInterceptor {

    /**
     * Maximum response body size permitted from an external LLM provider (64 KiB).
     */
    static final int MAX_RESPONSE_BYTES = 64 * 1024;

    /**
     * Checks whether an exception chain was caused by exceeding {@link #MAX_RESPONSE_BYTES}.
     *
     * @param throwable failure raised while reading the HTTP response
     * @return {@code true} if a {@link ResponseTooLargeException} appears in the cause chain
     */
    static boolean isResponseTooLarge(Throwable throwable) {
        Throwable cause = throwable;
        while (cause != null) {
            if (cause instanceof ResponseTooLargeException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * Enforces the maximum response byte limit via {@code Content-Length} and stream wrapping.
     *
     * @param request outgoing HTTP request
     * @param body serialized request body
     * @param execution downstream request execution
     * @return response whose body stream stops at {@link #MAX_RESPONSE_BYTES}
     * @throws IOException when the response exceeds the byte limit or fails to execute
     */
    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution) throws IOException {
        ClientHttpResponse response = execution.execute(request, body);
        if (response.getHeaders().getContentLength() > MAX_RESPONSE_BYTES) {
            response.close();
            throw new ResponseTooLargeException();
        }
        return new BoundedResponse(response);
    }

    private static final class BoundedResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;

        private BoundedResponse(ClientHttpResponse delegate) {
            this.delegate = delegate;
        }

        @Override
        public InputStream getBody() throws IOException {
            return new BoundedInputStream(delegate.getBody(), MAX_RESPONSE_BYTES);
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }

    private static final class BoundedInputStream extends FilterInputStream {

        private static final int SKIP_BUFFER_SIZE = 1024;

        private int remaining;

        private BoundedInputStream(InputStream input, int limit) {
            super(input);
            remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining == 0) {
                if (super.read() == -1) {
                    return -1;
                }
                throw new ResponseTooLargeException();
            }
            int value = super.read();
            if (value != -1) {
                remaining--;
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            if (remaining == 0) {
                return read();
            }
            int count = super.read(buffer, offset, Math.min(length, remaining));
            if (count > 0) {
                remaining -= count;
            }
            return count;
        }

        @Override
        public long skip(long count) throws IOException {
            if (count <= 0) {
                return 0;
            }
            // Read through the bounded stream so skipped bytes still count against the size cap.
            long skipped = 0;
            byte[] buffer = new byte[(int) Math.min(SKIP_BUFFER_SIZE, count)];
            while (skipped < count) {
                int read = read(buffer, 0, (int) Math.min(buffer.length, count - skipped));
                if (read == -1) {
                    break;
                }
                skipped += read;
            }
            return skipped;
        }
    }

    static final class ResponseTooLargeException extends IOException {

        private ResponseTooLargeException() {
            super("AI provider response exceeded the configured size limit.");
        }
    }
}
