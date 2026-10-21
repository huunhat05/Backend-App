package com.snaf.snaf_app.shared.infrastructure.ai;

import com.google.genai.types.Blob;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * DeepSeek (OpenAI-compatible Chat Completions) — bước cuối trong chuỗi dự phòng của
 * {@link GeminiClient} (Gemini chính → Gemini fallback-model → DeepSeek). deepseek-flash đọc
 * được ảnh (image_url base64) và trả JSON. Nhận cùng input dạng Gemini {@link Content} rồi tự
 * đổi sang messages của OpenAI. Không bao giờ ném exception ra ngoài — lỗi trả trong
 * {@link GeminiCallResult#failure()}.
 */
@Slf4j
@Component
public class DeepSeekClient {

    private final ObjectMapper objectMapper;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${app.deepseek.api-key:}")
    private String apiKey;

    @Value("${app.deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    @Value("${app.deepseek.model:deepseek-flash}")
    private String model;

    /** low/high/max — "low" để trả lời nhanh (thinking vẫn bật, chỉ nghĩ ít). */
    @Value("${app.deepseek.reasoning-effort:low}")
    private String reasoningEffort;

    @Value("${app.deepseek.timeout-ms:15000}")
    private int timeoutMs;

    public DeepSeekClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String model() {
        return model;
    }

    /** Có API key → được dùng trong chuỗi dự phòng. */
    public boolean isAvailable() {
        return StringUtils.hasText(apiKey);
    }

    public GeminiCallResult generate(String systemPrompt, List<Content> contents, GeminiOptions options) {
        long startedAt = System.currentTimeMillis();
        if (!isAvailable()) {
            return failure(startedAt, ErrorCode.AI_NOT_CONFIGURED);
        }
        try {
            String body = objectMapper.writeValueAsString(buildRequest(systemPrompt, contents, options));
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            // HttpRequest.timeout chỉ tính tới khi có HEADER; lúc đông tải DeepSeek trả 200 sớm rồi giữ
            // kết nối (dòng trống keep-alive) tới khi suy luận xong → body có thể kéo dài nhiều phút.
            // Chặn cả lần gọi bằng get(timeout) + cancel(true) (hủy exchange, JDK 16+).
            CompletableFuture<HttpResponse<String>> future =
                    http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            HttpResponse<String> response;
            try {
                response = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                future.cancel(true);
                log.warn("DeepSeek ({}) quá {}ms, hủy request", model, timeoutMs);
                return failure(startedAt, ErrorCode.AI_ANALYSIS_FAILED);
            }
            int latencyMs = (int) (System.currentTimeMillis() - startedAt);
            if (response.statusCode() / 100 != 2) {
                log.warn("DeepSeek trả HTTP {} sau {}ms: {}", response.statusCode(), latencyMs,
                        abbreviate(response.body()));
                return failure(startedAt, ErrorCode.AI_ANALYSIS_FAILED);
            }
            return parseResponse(response.body(), latencyMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return failure(startedAt, ErrorCode.AI_ANALYSIS_FAILED);
        } catch (Exception ex) {
            log.warn("Gọi DeepSeek ({}) thất bại sau {}ms: {}",
                    model, System.currentTimeMillis() - startedAt, ex.toString());
            return failure(startedAt, ErrorCode.AI_ANALYSIS_FAILED);
        }
    }

    ObjectNode buildRequest(String systemPrompt, List<Content> contents, GeminiOptions options) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", model);
        root.put("stream", false);
        root.putObject("thinking").put("type", "enabled");
        root.put("reasoning_effort", reasoningEffort);
        if (options.jsonResponse()) {
            root.putObject("response_format").put("type", "json_object");
        }
        if (options.maxOutputTokens() != null) {
            root.put("max_tokens", options.maxOutputTokens());
        }

        ArrayNode messages = root.putArray("messages");
        messages.addObject().put("role", "system").put("content", systemPrompt);
        for (Content content : contents) {
            // Gemini: "user" / "model" → OpenAI: "user" / "assistant". Ảnh chỉ được nằm ở tin user.
            boolean assistant = "model".equals(content.role().orElse("user"));
            ObjectNode message = messages.addObject().put("role", assistant ? "assistant" : "user");
            List<Part> parts = content.parts().orElse(List.of());
            if (assistant) {
                StringBuilder text = new StringBuilder();
                parts.forEach(p -> p.text().ifPresent(text::append));
                message.put("content", text.toString());
                continue;
            }
            ArrayNode blocks = message.putArray("content");
            for (Part part : parts) {
                part.text().ifPresent(t -> blocks.addObject().put("type", "text").put("text", t));
                part.inlineData().ifPresent(blob -> addImage(blocks, blob));
            }
        }
        return root;
    }

    private static void addImage(ArrayNode blocks, Blob blob) {
        byte[] data = blob.data().orElse(null);
        if (data == null) {
            return;
        }
        String mime = blob.mimeType().orElse("image/jpeg");
        blocks.addObject().put("type", "image_url").putObject("image_url")
                .put("url", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data));
    }

    GeminiCallResult parseResponse(String body, int latencyMs) {
        JsonNode root = objectMapper.readTree(body);
        JsonNode usage = root.path("usage");
        int prompt = usage.path("prompt_tokens").asInt(0);
        int cached = usage.path("prompt_cache_hit_tokens").asInt(0);
        int completion = usage.path("completion_tokens").asInt(0);
        int reasoning = usage.path("completion_tokens_details").path("reasoning_tokens").asInt(0);
        int output = Math.max(completion - reasoning, 0);
        int total = usage.path("total_tokens").asInt(prompt + completion);

        String text = root.path("choices").path(0).path("message").path("content").asString("");
        if (!StringUtils.hasText(text)) {
            log.warn("DeepSeek trả nội dung rỗng (finish_reason={})",
                    root.path("choices").path(0).path("finish_reason").asString(""));
            return new GeminiCallResult(null, prompt, cached, output, reasoning, total, latencyMs,
                    ErrorCode.AI_ANALYSIS_FAILED, model);
        }
        return new GeminiCallResult(text, prompt, cached, output, reasoning, total, latencyMs, null, model);
    }

    private GeminiCallResult failure(long startedAt, ErrorCode code) {
        return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                (int) (System.currentTimeMillis() - startedAt), code, model);
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
