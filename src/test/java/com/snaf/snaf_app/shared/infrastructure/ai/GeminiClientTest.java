package com.snaf.snaf_app.shared.infrastructure.ai;

import com.google.genai.errors.ClientException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.errors.ServerException;
import org.junit.jupiter.api.Test;

import java.io.InterruptedIOException;

import static org.assertj.core.api.Assertions.assertThat;

class GeminiClientTest {

    @Test
    void isTransient_networkErrorOrTimeout_retries() {
        assertThat(GeminiClient.isTransient(
                new GenAiIOException("Failed to execute HTTP request.", new InterruptedIOException("timeout")))).isTrue();
    }

    @Test
    void isTransient_busyOrServerError_retries() {
        assertThat(GeminiClient.isTransient(new ClientException(429, "RESOURCE_EXHAUSTED", "quota"))).isTrue();
        assertThat(GeminiClient.isTransient(new ServerException(503, "UNAVAILABLE", "overloaded"))).isTrue();
    }

    @Test
    void isTransient_badRequestOrPermission_doesNotRetry() {
        assertThat(GeminiClient.isTransient(new ClientException(400, "INVALID_ARGUMENT", "bad"))).isFalse();
        assertThat(GeminiClient.isTransient(new ClientException(403, "PERMISSION_DENIED", "denied"))).isFalse();
        assertThat(GeminiClient.isTransient(new IllegalStateException("boom"))).isFalse();
    }
}
