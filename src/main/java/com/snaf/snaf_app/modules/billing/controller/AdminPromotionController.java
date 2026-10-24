package com.snaf.snaf_app.modules.billing.controller;

import com.snaf.snaf_app.modules.billing.dto.request.UpdateFirstPurchasePromotionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.FirstPurchasePromotionResponse;
import com.snaf.snaf_app.modules.billing.services.PromotionService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Quản lý khuyến mãi lần nạp đầu gói MONTHLY — CHỈ ADMIN. */
@RestController
@RequestMapping("/api/v1/admin/promotions/first-purchase")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPromotionController {

    private final PromotionService promotionService;

    @GetMapping
    public ResponseEntity<ApiResponse<FirstPurchasePromotionResponse>> get() {
        return ok("Lấy cấu hình khuyến mãi thành công.", promotionService.getFirstPurchase());
    }

    @PutMapping
    public ResponseEntity<ApiResponse<FirstPurchasePromotionResponse>> update(
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody UpdateFirstPurchasePromotionRequest request) {
        return ok("Cập nhật khuyến mãi thành công.", promotionService.updateFirstPurchase(adminId, request));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String message, T result) {
        return ResponseEntity.ok(ApiResponse.<T>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
