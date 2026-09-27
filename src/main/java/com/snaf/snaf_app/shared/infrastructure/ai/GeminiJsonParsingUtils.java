package com.snaf.snaf_app.shared.infrastructure.ai;

import tools.jackson.databind.JsonNode;

/**
 * Helper ép giá trị JSON trả về từ Gemini về khoảng hợp lệ của MealItemRequest (model có thể
 * trả số âm/quá lớn/thiếu field) — dùng chung cho phân tích ảnh VÀ gợi ý món.
 */
public final class GeminiJsonParsingUtils {

    private GeminiJsonParsingUtils() {
    }

    public static String trimTo(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** calories/proteinG/fatG/carbsG — kẹp [0, max], làm tròn 1 chữ số thập phân. */
    public static double clampMacro(JsonNode n, double max) {
        double v = n.asDouble(0);
        if (Double.isNaN(v) || v < 0) {
            return 0;
        }
        return Math.min(Math.round(v * 10) / 10.0, max);
    }

    /** quantity — (0, 10000], null nếu ngoài khoảng/không có (khớp MealItemRequest, optional). */
    public static Double quantity(JsonNode n) {
        double v = n.asDouble(0);
        return (Double.isNaN(v) || v <= 0 || v > 10000) ? null : v;
    }
}
