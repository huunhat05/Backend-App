package com.snaf.snaf_app.modules.nutrition.controller;

import tools.jackson.databind.JsonNode;
import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealItemRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealScoreRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.FrequentFoodResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionMonthResponse;
import com.snaf.snaf_app.modules.nutrition.services.MealService;
import com.snaf.snaf_app.modules.nutrition.services.MealIdempotencyService;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * B2 — nhật ký bữa ăn (GET /nutrition + CRUD /meals). Mọi endpoint yêu cầu đăng nhập
 * (không có trong SecurityConfig.PUBLIC_ENDPOINTS → mặc định anyRequest().authenticated()).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MealController {

    private final MealService mealService;
    private final MealIdempotencyService mealIdempotencyService;

    /**
     * `date` nhận String thô (không phải @RequestParam LocalDate) — parse/validate thủ công
     * trong service qua DateUtils để trả đúng mã lỗi invalid_date (xem ProfileController).
     */
    @GetMapping("/nutrition")
    public ResponseEntity<ApiResponse<NutritionDayResponse>> getDay(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam String date) {
        NutritionDayResponse result = mealService.getDay(accountId, date);

        return ResponseEntity.ok(ApiResponse.<NutritionDayResponse>builder()
                .message("Lấy nhật ký dinh dưỡng trong ngày thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /** Tổng quan dinh dưỡng theo tháng — `month` dạng yyyy-MM (parse thủ công như `date`). */
    @GetMapping("/nutrition/month")
    public ResponseEntity<ApiResponse<NutritionMonthResponse>> getMonth(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam String month) {
        NutritionMonthResponse result = mealService.getMonth(accountId, month);

        return ResponseEntity.ok(ApiResponse.<NutritionMonthResponse>builder()
                .message("Lấy tổng quan dinh dưỡng theo tháng thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /** Món hay ăn để ghi lại 1 chạm — `limit` mặc định 6, kẹp 1..12 trong service. */
    @GetMapping("/meals/frequent")
    public ResponseEntity<ApiResponse<List<FrequentFoodResponse>>> getFrequent(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam(defaultValue = "6") int limit) {
        List<FrequentFoodResponse> result = mealService.getFrequentFoods(accountId, limit);

        return ResponseEntity.ok(ApiResponse.<List<FrequentFoodResponse>>builder()
                .message("Lấy danh sách món hay ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /** Chấm lại điểm bữa ăn khi user sửa món ở màn kết quả phân tích ảnh — KHÔNG tốn lượt AI. */
    @PostMapping("/meals/score")
    public ResponseEntity<ApiResponse<MealScore>> score(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody MealScoreRequest request) {
        MealScore result = mealService.score(accountId, request);

        return ResponseEntity.ok(ApiResponse.<MealScore>builder()
                .message("Chấm điểm bữa ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @PostMapping("/meals")
    public ResponseEntity<ApiResponse<MealResponse>> addMealItems(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody AddMealItemsRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        MealResponse result = idempotencyKey == null
                ? mealService.addMealItems(accountId, request)
                : mealIdempotencyService.addMealItems(accountId, request, idempotencyKey);

        return ResponseEntity.ok(ApiResponse.<MealResponse>builder()
                .message("Thêm món ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /**
     * Body nhận JsonNode thô (không map vào DTO cố định) để phân biệt "field không có trong
     * body" (giữ nguyên) với "field có, giá trị null" (xóa) — theo đúng semantics contract.
     */
    @PatchMapping("/meals/{mealId}")
    public ResponseEntity<ApiResponse<MealResponse>> patchMeal(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID mealId,
            @RequestBody JsonNode body) {
        MealResponse result = mealService.patchMeal(accountId, mealId, body);

        return ResponseEntity.ok(ApiResponse.<MealResponse>builder()
                .message("Cập nhật bữa ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @PutMapping("/meals/{mealId}/items/{itemId}")
    public ResponseEntity<ApiResponse<MealResponse>> updateItem(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID mealId,
            @PathVariable UUID itemId,
            @Valid @RequestBody MealItemRequest request) {
        MealResponse result = mealService.updateItem(accountId, mealId, itemId, request);

        return ResponseEntity.ok(ApiResponse.<MealResponse>builder()
                .message("Cập nhật món ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @DeleteMapping("/meals/{mealId}/items/{itemId}")
    public ResponseEntity<ApiResponse<MealResponse>> deleteItem(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID mealId,
            @PathVariable UUID itemId) {
        MealResponse result = mealService.deleteItem(accountId, mealId, itemId);

        return ResponseEntity.ok(ApiResponse.<MealResponse>builder()
                .message("Xóa món ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @DeleteMapping("/meals/{mealId}")
    public ResponseEntity<ApiResponse<Void>> deleteMeal(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID mealId) {
        mealService.deleteMeal(accountId, mealId);

        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .message("Xóa bữa ăn thành công.")
                .timestamp(LocalDateTime.now())
                .build());
    }
}
