package com.snaf.snaf_app.modules.nutrition.services;

import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionSuggestionResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;

import java.util.UUID;

public interface NutritionSuggestionService {

    /**
     * Gợi ý 0–3 món giúp bổ sung phần dinh dưỡng còn thiếu trong ngày, ưu tiên món Việt phổ
     * biến — xem contract mục 2.
     *
     * @param rawDate  ngày (yyyy-MM-dd), bắt buộc
     * @param mealType optional — null → suy theo giờ VN hiện tại
     * @param refresh  true → bỏ qua cache (tốn lượt AI)
     */
    NutritionSuggestionResponse getSuggestions(UUID accountId, String rawDate, MealType mealType, boolean refresh);
}
