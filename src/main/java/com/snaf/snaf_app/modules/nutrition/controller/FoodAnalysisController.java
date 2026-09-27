package com.snaf.snaf_app.modules.nutrition.controller;

import com.snaf.snaf_app.modules.nutrition.dto.response.FoodAnalysisResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.services.FoodAnalysisService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * AI phân tích ảnh món ăn. Yêu cầu đăng nhập (không nằm trong PUBLIC_ENDPOINTS → mặc định
 * authenticated). Chỉ trả gợi ý, không ghi DB — lưu vẫn đi qua POST /meals.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class FoodAnalysisController {

    private final FoodAnalysisService foodAnalysisService;

    @PostMapping(value = "/meals/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<FoodAnalysisResponse>> analyze(
            @AuthenticationPrincipal UUID accountId,
            @RequestPart("image") MultipartFile image,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "mealType", required = false) MealType mealType) {
        FoodAnalysisResponse result = foodAnalysisService.analyze(accountId, image, note, mealType);

        return ResponseEntity.ok(ApiResponse.<FoodAnalysisResponse>builder()
                .message("Phân tích ảnh món ăn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
