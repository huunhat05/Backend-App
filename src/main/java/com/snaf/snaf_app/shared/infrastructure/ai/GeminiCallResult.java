package com.snaf.snaf_app.shared.infrastructure.ai;

import com.snaf.snaf_app.shared.common.exception.ErrorCode;

/**
 * Kết quả 1 lần gọi Gemini — KHÔNG ném exception để caller luôn có đủ usage/latency mà ghi
 * ai_usage_logs kể cả khi thất bại, rồi mới tự quyết định ném ApiException(failure) lên trên.
 * {@code failure() == null} → thành công, {@code text()} có giá trị.
 * Dùng chung cho FOOD_ANALYSIS, MEAL_SUGGESTION, COACH_CHAT (xem GeminiClient).
 */
public record GeminiCallResult(String text, int promptTokens, int cachedTokens, int outputTokens,
                                int thinkingTokens, int totalTokens, Integer latencyMs, ErrorCode failure,
                                String model) {
    public static final GeminiCallResult EMPTY = new GeminiCallResult(null, 0, 0, 0, 0, 0, null, null);

    /** Không rõ model đã trả lời (vd chưa gọi được) — caller ghi theo model cấu hình. */
    public GeminiCallResult(String text, int promptTokens, int cachedTokens, int outputTokens,
                            int thinkingTokens, int totalTokens, Integer latencyMs, ErrorCode failure) {
        this(text, promptTokens, cachedTokens, outputTokens, thinkingTokens, totalTokens, latencyMs, failure, null);
    }

    /** Model thực sự xử lý lần gọi (chính hoặc dự phòng), null → {@code defaultModel}. */
    public String modelOr(String defaultModel) {
        return model != null ? model : defaultModel;
    }
}
