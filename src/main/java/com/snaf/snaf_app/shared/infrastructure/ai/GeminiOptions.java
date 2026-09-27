package com.snaf.snaf_app.shared.infrastructure.ai;

import lombok.Builder;

/**
 * Tham số cho 1 lần gọi {@link GeminiClient#generate}.
 * - {@code seed}: cố định để cùng input cho kết quả càng giống nhau càng tốt (phân tích ảnh,
 *   gợi ý món — Google không bảo đảm 100%); để null với chat (không cần ổn định).
 * - {@code jsonResponse}: true → ép Gemini trả JSON thuần (phân tích ảnh, gợi ý món).
 * - {@code maxOutputTokens}: giới hạn độ dài trả lời (chat coach ~800 token để câu trả lời gọn).
 */
@Builder
public record GeminiOptions(float temperature, Integer seed, Integer maxOutputTokens, boolean jsonResponse) {

    /** Phân tích ảnh/gợi ý món: JSON thuần, temperature 0, seed cố định để ổn định kết quả. */
    public static GeminiOptions jsonDeterministic(int seed) {
        return GeminiOptions.builder().temperature(0f).seed(seed).jsonResponse(true).build();
    }

    /** AI Coach: text thường, có chút biến thiên tự nhiên, giới hạn độ dài trả lời. */
    public static GeminiOptions chat(int maxOutputTokens) {
        return GeminiOptions.builder().temperature(0.6f).jsonResponse(false).maxOutputTokens(maxOutputTokens).build();
    }
}
