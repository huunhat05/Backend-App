package com.snaf.snaf_app.modules.nutrition.services;

import tools.jackson.databind.JsonNode;
import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealItemRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;

import java.util.UUID;

public interface MealService {

    NutritionDayResponse getDay(UUID accountId, String rawDate);

    MealResponse addMealItems(UUID accountId, AddMealItemsRequest request);

    MealResponse patchMeal(UUID accountId, UUID mealId, JsonNode body);

    MealResponse updateItem(UUID accountId, UUID mealId, UUID itemId, MealItemRequest request);

    MealResponse deleteItem(UUID accountId, UUID mealId, UUID itemId);

    void deleteMeal(UUID accountId, UUID mealId);
}
