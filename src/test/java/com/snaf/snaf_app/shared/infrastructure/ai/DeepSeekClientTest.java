package com.snaf.snaf_app.shared.infrastructure.ai;

import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** DeepSeekClient: đổi Content dạng Gemini → request OpenAI, và đọc usage/text từ response. */
class DeepSeekClientTest {

    private DeepSeekClient client;

    @BeforeEach
    void setUp() {
        client = new DeepSeekClient(JsonMapper.builder().build());
        ReflectionTestUtils.setField(client, "apiKey", "sk-test");
        ReflectionTestUtils.setField(client, "model", "deepseek-flash");
        ReflectionTestUtils.setField(client, "reasoningEffort", "low");
    }

    @Test
    void buildsOpenAiRequestWithImageJsonModeAndLowEffort() {
        Content user = Content.fromParts(Part.fromBytes(new byte[]{1, 2, 3}, "image/jpeg"), Part.fromText("Phân tích"));
        JsonNode req = client.buildRequest("SYS", List.of(user), GeminiOptions.jsonDeterministic(42));

        assertThat(req.path("model").asString()).isEqualTo("deepseek-flash");
        assertThat(req.path("reasoning_effort").asString()).isEqualTo("low");
        assertThat(req.path("response_format").path("type").asString()).isEqualTo("json_object");
        assertThat(req.path("messages").path(0).path("role").asString()).isEqualTo("system");
        JsonNode blocks = req.path("messages").path(1).path("content");
        assertThat(blocks.path(0).path("type").asString()).isEqualTo("image_url");
        assertThat(blocks.path(0).path("image_url").path("url").asString()).isEqualTo("data:image/jpeg;base64,AQID");
        assertThat(blocks.path(1).path("text").asString()).isEqualTo("Phân tích");
    }

    @Test
    void mapsGeminiModelRoleToAssistantTextAndAddsMaxTokens() {
        List<Content> history = List.of(
                Content.builder().role("user").parts(Part.fromText("Hi")).build(),
                Content.builder().role("model").parts(Part.fromText("Chào bạn")).build());
        JsonNode req = client.buildRequest("SYS", history, GeminiOptions.chat(800));

        assertThat(req.path("messages").path(2).path("role").asString()).isEqualTo("assistant");
        assertThat(req.path("messages").path(2).path("content").asString()).isEqualTo("Chào bạn");
        assertThat(req.path("max_tokens").asInt()).isEqualTo(800);
        assertThat(req.has("response_format")).isFalse();
    }

    @Test
    void parsesTextAndSplitsReasoningTokens() {
        String body = """
                {"choices":[{"message":{"content":"{\\"food\\":true}"},"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":4000,"prompt_cache_hit_tokens":1000,"completion_tokens":500,
                          "completion_tokens_details":{"reasoning_tokens":200},"total_tokens":4500}}
                """;
        GeminiCallResult r = client.parseResponse(body, 1234);

        assertThat(r.failure()).isNull();
        assertThat(r.text()).isEqualTo("{\"food\":true}");
        assertThat(r.model()).isEqualTo("deepseek-flash");
        assertThat(r.promptTokens()).isEqualTo(4000);
        assertThat(r.cachedTokens()).isEqualTo(1000);
        assertThat(r.outputTokens()).isEqualTo(300);
        assertThat(r.thinkingTokens()).isEqualTo(200);
    }

    @Test
    void emptyContentIsFailure() {
        GeminiCallResult r = client.parseResponse("{\"choices\":[{\"message\":{\"content\":\"\"}}],\"usage\":{}}", 10);
        assertThat(r.failure()).isEqualTo(ErrorCode.AI_ANALYSIS_FAILED);
    }

    @Test
    void notAvailableWithoutKey() {
        ReflectionTestUtils.setField(client, "apiKey", "");
        assertThat(client.isAvailable()).isFalse();
        assertThat(client.generate("SYS", List.of(), GeminiOptions.chat(10)).failure())
                .isEqualTo(ErrorCode.AI_NOT_CONFIGURED);
    }
}
