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

import java.util.ArrayList;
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

    /**
     * Model Gemini dự phòng — bước 2 của chuỗi (trước DeepSeek). Gemini 3.x dùng quota chia sẻ toàn cầu:
     * lúc model chính quá tải (429/treo) gọi lại chính nó thường vẫn lỗi, model khác có tài
     * nguyên riêng. Để trống = không dùng.
     */
    @Value("${app.gemini.fallback-model:}")
    private String fallbackModel;

    /** Trần thời gian cho MỖI lần gọi (gồm cả lấy token, gửi, chờ trả lời). */
    @Value("${app.gemini.timeout-ms:15000}")
    private int timeoutMs;

    /** Số bước tối đa của chuỗi dự phòng (xem attemptPlan). */
    @Value("${app.gemini.max-attempts:3}")
    private int maxAttempts;

    @Value("${app.gemini.thinking-level:LOW}")
    private String thinkingLevelConfig;

    private final DeepSeekClient deepSeekClient;

    private volatile Client client;

    public GeminiClient(DeepSeekClient deepSeekClient) {
        this.deepSeekClient = deepSeekClient;
    }

    public String model() {
        return model;
    }

    /**
     * Gọi lần lượt theo chuỗi dự phòng (xem {@link #attemptPlan}): Gemini chính → Gemini
     * fallback-model → DeepSeek (nếu có API key), mỗi bước tối đa timeout-ms. Bước nào lỗi (timeout, 429,
     * 5xx, lỗi mạng...) thì chuyển bước sau; Gemini trả rỗng (safety filter) thì dừng vì đổi model
     * cũng không giúp. Không bao giờ ném exception ra ngoài (xem {@link GeminiCallResult}) — caller
     * ghi usage rồi mới quyết định ném ApiException lên trên.
     */
    public GeminiCallResult generate(String systemPrompt, List<Content> contents, GeminiOptions options) {
        long startedAt = System.currentTimeMillis();
        GenerateContentConfig config = buildConfig(systemPrompt, options);
        List<String> plan = attemptPlan(options.maxAttempts() != null
                ? Math.max(1, options.maxAttempts()) : this.maxAttempts);

        for (int i = 0; ; i++) {
            String attemptModel = plan.get(i);
            int attempt = i + 1;
            boolean last = attempt == plan.size();

            if (attemptModel.equals(deepSeekClient.model()) && deepSeekClient.isAvailable()) {
                GeminiCallResult r = deepSeekClient.generate(systemPrompt, contents, options);
                if (r.failure() == null || last) {
                    return withTotalLatency(r, startedAt);
                }
                log.warn("DeepSeek lỗi lần {}/{} sau {}ms, chuyển sang {}",
                        attempt, plan.size(), r.latencyMs(), plan.get(i + 1));
                continue;
            }

            Client c;
            try {
                c = client();
            } catch (ApiException ex) {
                // vd AI_NOT_CONFIGURED — chưa gọi được Gemini nên không có usage.
                return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                        (int) (System.currentTimeMillis() - startedAt), ex.getErrorCode(), attemptModel);
            }
            long attemptStartedAt = System.currentTimeMillis();
            try {
                GenerateContentResponse response = c.models.generateContent(attemptModel, contents, config);
                int latencyMs = (int) (System.currentTimeMillis() - startedAt);
                if (latencyMs >= SLOW_CALL_MS) {
                    log.warn("Gọi AI chậm: tổng={}ms (lần {}, model={}, lần này={}ms)",
                            latencyMs, attempt, attemptModel, System.currentTimeMillis() - attemptStartedAt);
                }
                int[] usage = extractUsage(response);
                String text = response.text();
                if (!StringUtils.hasText(text)) {
                    log.warn("Gemini trả về rỗng (có thể bị chặn bởi safety filter)");
                    return new GeminiCallResult(null, usage[0], usage[1], usage[2], usage[3], usage[4],
                            latencyMs, ErrorCode.AI_ANALYSIS_FAILED, attemptModel);
                }
                return new GeminiCallResult(text, usage[0], usage[1], usage[2], usage[3], usage[4], latencyMs, null,
                        attemptModel);
            } catch (Exception ex) {
                // Ghi cả chuỗi nguyên nhân + stack trace: GenAiIOException chỉ bọc lỗi thật bên trong
                // (timeout, kết nối bị đóng, lỗi lấy token...), ex.toString() không cho thấy.
                long now = System.currentTimeMillis();
                if (!last) {
                    log.warn("Gọi Gemini ({}) lỗi lần {}/{} sau {}ms, chuyển sang {}: {}",
                            attemptModel, attempt, plan.size(), now - attemptStartedAt, plan.get(i + 1),
                            causeChain(ex), ex);
                    if (isTransient(ex)) {
                        resetClient(c); // kết nối mới cho lần gọi Gemini sau
                    }
                    continue;
                }
                log.error("Gọi Gemini ({}) thất bại lần {}/{} sau {}ms (tổng {}ms): {}",
                        attemptModel, attempt, plan.size(), now - attemptStartedAt, now - startedAt,
                        causeChain(ex), ex);
                return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                        (int) (now - startedAt), ErrorCode.AI_ANALYSIS_FAILED, attemptModel);
            }
        }
    }

    /**
     * Thứ tự model, cắt theo maxAttempts: [Gemini chính, Gemini fallback-model (nếu có), DeepSeek
     * (nếu có key)]. Không cấu hình dự phòng nào → gọi lại model chính như cũ.
     */
    List<String> attemptPlan(int maxAttempts) {
        List<String> plan = new ArrayList<>();
        plan.add(model);
        if (StringUtils.hasText(fallbackModel)) {
            plan.add(fallbackModel);
        }
        if (deepSeekClient.isAvailable()) {
            plan.add(deepSeekClient.model());
        }
        while (plan.size() == 1 && plan.size() < maxAttempts) {
            plan.add(model);
        }
        return List.copyOf(plan.subList(0, Math.min(maxAttempts, plan.size())));
    }

    /** latencyMs của kết quả = tổng thời gian cả chuỗi (giống các bước Gemini). */
    private static GeminiCallResult withTotalLatency(GeminiCallResult r, long startedAt) {
        return new GeminiCallResult(r.text(), r.promptTokens(), r.cachedTokens(), r.outputTokens(),
                r.thinkingTokens(), r.totalTokens(), (int) (System.currentTimeMillis() - startedAt),
                r.failure(), r.model());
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
