package com.snaf.snaf_app.modules.aiusage.enums;

/**
 * Kết quả 1 lần gọi phân tích ảnh (analyze) đã đi qua validation + daily-limit:
 * - CACHE_HIT: trả kết quả từ cache Redis, KHÔNG gọi Gemini (token/cost = 0).
 * - SUCCESS  : Gemini trả về, nhận diện được món ăn (food = true).
 * - NO_FOOD  : Gemini trả về, ảnh không phải đồ ăn/thức uống (food = false).
 * - FAILED   : lỗi khi gọi Gemini, response rỗng, hoặc parse JSON thất bại.
 */
public enum AiUsageStatus {
    SUCCESS,
    NO_FOOD,
    FAILED,
    CACHE_HIT
}
