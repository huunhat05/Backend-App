package com.snaf.snaf_app.modules.nutrition.controller;

import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionSuggestionResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.services.NutritionSuggestionService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Gợi ý món còn thiếu (GET /nutrition/suggestions) — yêu cầu đăng nhập, xem contract mục 2. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class NutritionSuggestionController {

    private final NutritionSuggestionService nutritionSuggestionService;

    @GetMapping("/nutrition/suggestions")
    public ResponseEntity<ApiResponse<NutritionSuggestionResponse>> getSuggestions(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam String date,
            @RequestParam(required = false) MealType mealType,
            @RequestParam(defaultValue = "false") boolean refresh) {
        NutritionSuggestionResponse result = nutritionSuggestionService.getSuggestions(accountId, date, mealType, refresh);

        return ResponseEntity.ok(ApiResponse.<NutritionSuggestionResponse>builder()
                .message("Lấy gợi ý món ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
