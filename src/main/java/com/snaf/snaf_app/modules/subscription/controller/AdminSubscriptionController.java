package com.snaf.snaf_app.modules.subscription.controller;

import com.snaf.snaf_app.modules.subscription.dto.request.GrantSubscriptionRequest;
import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Admin xem/cấp/thu hồi Pro tay — dùng khi chưa có cổng thanh toán, tặng Pro, hỗ trợ khách. */
@RestController
@RequestMapping("/api/v1/admin/subscriptions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminSubscriptionController {

    private final EntitlementService entitlementService;

    @GetMapping("/{accountId}")
    public ResponseEntity<ApiResponse<EntitlementsResponse>> get(@PathVariable UUID accountId) {
        return ok("Lấy thông tin gói thành công.", entitlementService.getEntitlements(accountId));
    }

    @PostMapping("/{accountId}")
    public ResponseEntity<ApiResponse<EntitlementsResponse>> grant(
            @PathVariable UUID accountId,
            @Valid @RequestBody GrantSubscriptionRequest request) {
        return ok("Cấp gói Pro thành công.",
                entitlementService.grant(accountId, request.getDays(), request.getNote()));
    }

    @DeleteMapping("/{accountId}")
    public ResponseEntity<ApiResponse<EntitlementsResponse>> revoke(@PathVariable UUID accountId) {
        return ok("Thu hồi gói Pro thành công.", entitlementService.revoke(accountId));
    }

    private static ResponseEntity<ApiResponse<EntitlementsResponse>> ok(String message, EntitlementsResponse result) {
        return ResponseEntity.ok(ApiResponse.<EntitlementsResponse>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
