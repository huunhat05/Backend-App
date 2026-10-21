package com.snaf.snaf_app.shared.infrastructure.ai;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Thứ tự chuỗi dự phòng của GeminiClient. */
class GeminiClientPlanTest {

    private GeminiClient client(String deepSeekKey, String fallbackModel) {
        DeepSeekClient deepSeek = new DeepSeekClient(JsonMapper.builder().build());
        ReflectionTestUtils.setField(deepSeek, "apiKey", deepSeekKey);
        ReflectionTestUtils.setField(deepSeek, "model", "deepseek-flash");
        GeminiClient g = new GeminiClient(deepSeek);
        ReflectionTestUtils.setField(g, "model", "gemini-3.8-flash");
        ReflectionTestUtils.setField(g, "fallbackModel", fallbackModel);
        return g;
    }

    @Test
    void fullChainPrimaryThenFallbackThenDeepSeek() {
        assertThat(client("sk", "gemini-3.7-flash").attemptPlan(3))
                .containsExactly("gemini-3.8-flash", "gemini-3.7-flash", "deepseek-flash");
    }

    @Test
    void cutByMaxAttempts() {
        assertThat(client("sk", "gemini-3.7-flash").attemptPlan(1)).containsExactly("gemini-3.8-flash");
    }

    @Test
    void skipsDeepSeekWithoutKey() {
        assertThat(client("", "gemini-3.7-flash").attemptPlan(3))
                .containsExactly("gemini-3.8-flash", "gemini-3.7-flash");
    }

    @Test
    void noFallbackRetriesPrimaryLikeBefore() {
        assertThat(client("", "").attemptPlan(2)).containsExactly("gemini-3.8-flash", "gemini-3.8-flash");
    }
}
