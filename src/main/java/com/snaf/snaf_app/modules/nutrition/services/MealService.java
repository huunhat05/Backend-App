package com.snaf.snaf_app.modules.nutrition.services;

import tools.jackson.databind.JsonNode;
import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealItemRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealScoreRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionMonthResponse;
import com.snaf.snaf_app.shared.common.dto.MealScore;

import java.util.UUID;

public interface MealService {

    NutritionDayResponse getDay(UUID accountId, String rawDate);

    /** GET /nutrition/month — tổng quan theo tháng, `rawMonth` dạng yyyy-MM. */
    NutritionMonthResponse getMonth(UUID accountId, String rawMonth);

    MealResponse addMealItems(UUID accountId, AddMealItemsRequest request);

    /** POST /meals/score — chấm lại điểm, KHÔNG tốn lượt AI. null nếu user chưa có targets. */
    MealScore score(UUID accountId, MealScoreRequest request);

    MealResponse patchMeal(UUID accountId, UUID mealId, JsonNode body);

    MealResponse updateItem(UUID accountId, UUID mealId, UUID itemId, MealItemRequest request);

    MealResponse deleteItem(UUID accountId, UUID mealId, UUID itemId);

    void deleteMeal(UUID accountId, UUID mealId);
}
