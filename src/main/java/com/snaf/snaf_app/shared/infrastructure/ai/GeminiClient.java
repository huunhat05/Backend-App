package com.snaf.snaf_app.shared.infrastructure.ai;

import com.google.genai.Client;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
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
import java.util.Set;

/**
 * Wrapper dùng chung cho mọi tính năng gọi Gemini trên Vertex AI (phân tích ảnh món ăn, gợi ý
 * món còn thiếu, AI Coach). Client dựng lười ở lần gọi đầu để thiếu cấu hình GCP không làm app
 * không khởi động được (xem GeminiFoodAnalysisService bản gốc — logic giữ nguyên, chỉ tách ra
 * để tái sử dụng giữa các service).
 */
@Slf4j
@Component
public class GeminiClient {

    /** Lần gọi thành công chậm hơn mốc này thì ghi WARN (bình thường chỉ 2-6s). */
    private static final long SLOW_CALL_MS = 15_000;

    private static final Set<Integer> RETRYABLE_HTTP_CODES = Set.of(408, 429, 500, 502, 503, 504);

    @Value("${app.gemini.project-id:}")
    private String projectId;

    @Value("${app.gemini.location:global}")
    private String location;

    @Value("${app.gemini.model:gemini-3.8-flash}")
    private String model;

    /** Trần thời gian cho MỖI lần gọi (gồm cả lấy token, gửi, chờ trả lời). */
    @Value("${app.gemini.timeout-ms:20000}")
    private int timeoutMs;

    /** Số lần gọi tối đa (lần đầu + gọi lại khi lỗi tạm thời). */
    @Value("${app.gemini.max-attempts:2}")
    private int maxAttempts;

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
        GenerateContentConfig config = buildConfig(systemPrompt, options);

        // Thỉnh thoảng 1 request treo (đo thực tế: token y hệt lần nhanh nhưng mất 40-55s), lần gọi
        // lại thường xong trong 3-5s → mỗi lần chỉ chờ timeout-ms, lỗi tạm thời thì dựng client mới
        // (kết nối mới) rồi gọi lại, thay vì để SDK tự retry ngầm trên kết nối cũ.
        for (int attempt = 1; ; attempt++) {
            Client c;
            try {
                c = client();
            } catch (ApiException ex) {
                // vd AI_NOT_CONFIGURED — chưa gọi được Gemini nên không có usage.
                return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                        (int) (System.currentTimeMillis() - startedAt), ex.getErrorCode());
            }
            long attemptStartedAt = System.currentTimeMillis();
            try {
                GenerateContentResponse response = c.models.generateContent(model, contents, config);
                int latencyMs = (int) (System.currentTimeMillis() - startedAt);
                if (latencyMs >= SLOW_CALL_MS) {
                    log.warn("Gọi Gemini chậm: tổng={}ms (lần {}, lần này={}ms)",
                            latencyMs, attempt, System.currentTimeMillis() - attemptStartedAt);
                }
                int[] usage = extractUsage(response);
                String text = response.text();
                if (!StringUtils.hasText(text)) {
                    log.warn("Gemini trả về rỗng (có thể bị chặn bởi safety filter)");
                    return new GeminiCallResult(null, usage[0], usage[1], usage[2], usage[3], usage[4],
                            latencyMs, ErrorCode.AI_ANALYSIS_FAILED);
                }
                return new GeminiCallResult(text, usage[0], usage[1], usage[2], usage[3], usage[4], latencyMs, null);
            } catch (Exception ex) {
                // Ghi cả chuỗi nguyên nhân + stack trace: GenAiIOException chỉ bọc lỗi thật bên trong
                // (timeout, kết nối bị đóng, lỗi lấy token...), ex.toString() không cho thấy.
                long now = System.currentTimeMillis();
                boolean retry = attempt < maxAttempts && isTransient(ex);
                if (retry) {
                    log.warn("Gọi Gemini lỗi lần {}/{} sau {}ms, dựng kết nối mới và gọi lại: {}",
                            attempt, maxAttempts, now - attemptStartedAt, causeChain(ex), ex);
                    resetClient(c);
                    continue;
                }
                log.error("Gọi Gemini thất bại lần {}/{} sau {}ms (tổng {}ms): {}",
                        attempt, maxAttempts, now - attemptStartedAt, now - startedAt, causeChain(ex), ex);
                return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                        (int) (now - startedAt), ErrorCode.AI_ANALYSIS_FAILED);
            }
        }
    }

    private GenerateContentConfig buildConfig(String systemPrompt, GeminiOptions options) {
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
        return configBuilder.build();
    }

    /** Lỗi mạng/timeout hoặc Google báo bận (408/429/5xx) → đáng gọi lại; lỗi 400/403... thì không. */
    static boolean isTransient(Throwable ex) {
        if (ex instanceof GenAiIOException) {
            return true;
        }
        if (ex instanceof com.google.genai.errors.ApiException apiEx) {
            return RETRYABLE_HTTP_CODES.contains(apiEx.code());
        }
        return false;
    }

    /** "A: msg <- B: msg <- ..." — tóm tắt chuỗi cause trên 1 dòng để grep log cho nhanh. */
    private static String causeChain(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Throwable t = ex;
        for (int depth = 0; t != null && depth < 8; depth++) {
            if (depth > 0) {
                sb.append(" <- ");
            }
            sb.append(t.getClass().getName()).append(": ").append(t.getMessage());
            if (t.getCause() == t) {
                break;
            }
            t = t.getCause();
        }
        return sb.toString();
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
                            .httpOptions(HttpOptions.builder()
                                    .timeout(timeoutMs)
                                    // Tắt retry ngầm của SDK (mặc định 5 lần, backoff tới 60s) —
                                    // generate() tự gọi lại trên kết nối mới, kiểm soát được tổng thời gian.
                                    .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                                    .build())
                            .build();
                } catch (Exception ex) {
                    log.error("Không khởi tạo được Vertex AI client (kiểm tra GOOGLE_APPLICATION_CREDENTIALS): {}", ex.toString());
                    throw new ApiException(ErrorCode.AI_NOT_CONFIGURED);
                }
            }
            return client;
        }
    }

    /**
     * Bỏ client (và connection pool) đang dùng để lần gọi sau dựng client mới. KHÔNG close client
     * cũ: request khác có thể vẫn đang chạy trên nó; pool/thread OkHttp rảnh sẽ tự dọn.
     */
    private void resetClient(Client stale) {
        synchronized (this) {
            if (client == stale) {
                client = null;
            }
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
