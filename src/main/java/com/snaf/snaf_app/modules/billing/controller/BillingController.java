package com.snaf.snaf_app.modules.billing.controller;

import com.snaf.snaf_app.modules.billing.dto.request.CheckoutRequest;
import com.snaf.snaf_app.modules.billing.dto.response.CheckoutSessionResponse;
import com.snaf.snaf_app.modules.billing.services.CheckoutService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Checkout gói Pro bằng chuyển khoản QR (SePay). Số tiền do server quyết định theo cycle. */
@RestController
@RequestMapping("/api/v1/billing/checkout")
@RequiredArgsConstructor
public class BillingController {

    private final CheckoutService checkoutService;

    @PostMapping
    public ResponseEntity<ApiResponse<CheckoutSessionResponse>> create(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody CheckoutRequest request) {
        return ok("Tạo phiên thanh toán thành công.", checkoutService.createCheckout(accountId, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<CheckoutSessionResponse>> get(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID id) {
        return ok("Lấy trạng thái thanh toán thành công.", checkoutService.getCheckout(accountId, id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<CheckoutSessionResponse>> cancel(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable UUID id) {
        return ok("Hủy phiên thanh toán thành công.", checkoutService.cancelCheckout(accountId, id));
    }

    private static ResponseEntity<ApiResponse<CheckoutSessionResponse>> ok(String message, CheckoutSessionResponse result) {
        return ResponseEntity.ok(ApiResponse.<CheckoutSessionResponse>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
