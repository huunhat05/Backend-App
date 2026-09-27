package com.snaf.snaf_app.shared.infrastructure.ai;

import com.google.genai.Client;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.ThinkingConfig;
import com.google.genai.types.ThinkingLevel;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * Wrapper dùng chung cho mọi tính năng gọi Gemini trên Vertex AI (phân tích ảnh món ăn, gợi ý
 * món còn thiếu, AI Coach). Client dựng lười ở lần gọi đầu để thiếu cấu hình GCP không làm app
 * không khởi động được (xem GeminiFoodAnalysisService bản gốc — logic giữ nguyên, chỉ tách ra
 * để tái sử dụng giữa các service).
 */
@Slf4j
@Component
public class GeminiClient {

    @Value("${app.gemini.project-id:}")
    private String projectId;

    @Value("${app.gemini.location:global}")
    private String location;

    @Value("${app.gemini.model:gemini-3.8-flash}")
    private String model;

    @Value("${app.gemini.timeout-ms:45000}")
    private int timeoutMs;

    @Value("${app.gemini.thinking-level:LOW}")
    private String thinkingLevelConfig;

    private volatile Client client;

    public String model() {
        return model;
    }

    /**
     * Gọi generateContent với 1 hoặc nhiều Content (multi-turn — xem AI Coach). Không bao giờ
     * ném exception ra ngoài (xem {@link GeminiCallResult}) — caller ghi usage rồi mới quyết
     * định ném ApiException lên trên.
     */
    public GeminiCallResult generate(String systemPrompt, List<Content> contents, GeminiOptions options) {
        long startedAt = System.currentTimeMillis();
        try {
            Client c = client();
            GenerateContentConfig.Builder configBuilder = GenerateContentConfig.builder()
                    .systemInstruction(Content.fromParts(com.google.genai.types.Part.fromText(systemPrompt)))
                    .temperature(options.temperature())
                    .thinkingConfig(ThinkingConfig.builder().thinkingLevel(thinkingLevel()).build());
            if (options.jsonResponse()) {
                configBuilder.responseMimeType("application/json");
            }
            if (options.seed() != null) {
                configBuilder.seed(options.seed());
            }
            if (options.maxOutputTokens() != null) {
                configBuilder.maxOutputTokens(options.maxOutputTokens());
            }

            GenerateContentResponse response = c.models.generateContent(model, contents, configBuilder.build());
            int latencyMs = (int) (System.currentTimeMillis() - startedAt);
            int[] usage = extractUsage(response);
            String text = response.text();
            if (!StringUtils.hasText(text)) {
                log.warn("Gemini trả về rỗng (có thể bị chặn bởi safety filter)");
                return new GeminiCallResult(null, usage[0], usage[1], usage[2], usage[3], usage[4],
                        latencyMs, ErrorCode.AI_ANALYSIS_FAILED);
            }
            return new GeminiCallResult(text, usage[0], usage[1], usage[2], usage[3], usage[4], latencyMs, null);
        } catch (ApiException ex) {
            // vd AI_NOT_CONFIGURED từ client() — chưa gọi được Gemini nên không có usage.
            return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                    (int) (System.currentTimeMillis() - startedAt), ex.getErrorCode());
        } catch (Exception ex) {
            log.error("Gọi Gemini thất bại: {}", ex.toString());
            return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                    (int) (System.currentTimeMillis() - startedAt), ErrorCode.AI_ANALYSIS_FAILED);
        }
    }

    /** [promptTokens, cachedTokens, outputTokens(candidates), thinkingTokens, totalTokens]. */
    private static int[] extractUsage(GenerateContentResponse response) {
        return response.usageMetadata().map(GeminiClient::toUsageArray).orElse(new int[]{0, 0, 0, 0, 0});
    }

    private static int[] toUsageArray(GenerateContentResponseUsageMetadata m) {
        int prompt = m.promptTokenCount().orElse(0);
        int cached = m.cachedContentTokenCount().orElse(0);
        int output = m.candidatesTokenCount().orElse(0);
        int thinking = m.thoughtsTokenCount().orElse(0);
        int total = m.totalTokenCount().orElse(prompt + output + thinking);
        return new int[]{prompt, cached, output, thinking, total};
    }

    /** Ép config text (LOW/MEDIUM/...) về ThinkingLevel; sai/không nhận diện được → LOW (nhanh). */
    private ThinkingLevel thinkingLevel() {
        try {
            return new ThinkingLevel(ThinkingLevel.Known.valueOf(thinkingLevelConfig.trim().toUpperCase()));
        } catch (Exception ex) {
            log.warn("app.gemini.thinking-level='{}' không hợp lệ, dùng LOW", thinkingLevelConfig);
            return new ThinkingLevel(ThinkingLevel.Known.LOW);
        }
    }

    private Client client() {
        Client c = client;
        if (c != null) {
            return c;
        }
        if (!StringUtils.hasText(projectId)) {
            throw new ApiException(ErrorCode.AI_NOT_CONFIGURED);
        }
        synchronized (this) {
            if (client == null) {
                try {
                    client = Client.builder()
                            .vertexAI(true)
                            .project(projectId)
                            .location(location)
                            .httpOptions(HttpOptions.builder().timeout(timeoutMs).build())
                            .build();
                } catch (Exception ex) {
                    log.error("Không khởi tạo được Vertex AI client (kiểm tra GOOGLE_APPLICATION_CREDENTIALS): {}", ex.toString());
                    throw new ApiException(ErrorCode.AI_NOT_CONFIGURED);
                }
            }
            return client;
        }
    }

    @PreDestroy
    void close() {
        Client c = client;
        if (c != null) {
            c.close();
        }
    }
}
