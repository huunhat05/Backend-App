package com.snaf.snaf_app.modules.billing.controller;

import com.snaf.snaf_app.modules.billing.dto.response.PlansResponse;
import com.snaf.snaf_app.modules.billing.services.PricingService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Bảng giá gói Pro theo từng user (có khuyến mãi lần nạp đầu) — Cache-Control: no-store. */
@RestController
@RequestMapping("/api/v1/billing/plans")
@RequiredArgsConstructor
public class BillingPlansController {

    private final PricingService pricingService;

    @GetMapping
    public ResponseEntity<ApiResponse<PlansResponse>> getPlans(@AuthenticationPrincipal UUID accountId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.<PlansResponse>builder()
                        .message("Lấy bảng giá thành công.")
                        .result(pricingService.getPlans(accountId))
                        .timestamp(LocalDateTime.now())
                        .build());
    }
}
