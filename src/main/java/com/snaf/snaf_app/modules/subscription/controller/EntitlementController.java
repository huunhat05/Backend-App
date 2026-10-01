package com.snaf.snaf_app.modules.subscription.controller;

import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Gói Free/Pro của chính user đang đăng nhập. */
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class EntitlementController {

    private final EntitlementService entitlementService;

    @GetMapping("/entitlements")
    public ResponseEntity<ApiResponse<EntitlementsResponse>> getEntitlements(@AuthenticationPrincipal UUID accountId) {
        EntitlementsResponse result = entitlementService.getEntitlements(accountId);

        return ResponseEntity.ok(ApiResponse.<EntitlementsResponse>builder()
                .message("Lấy thông tin gói thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
