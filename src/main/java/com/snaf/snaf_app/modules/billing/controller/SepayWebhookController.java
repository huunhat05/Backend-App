package com.snaf.snaf_app.modules.billing.controller;

import com.snaf.snaf_app.modules.billing.services.SepayWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Webhook SePay — PUBLIC (SecurityConfig.PUBLIC_ENDPOINTS), xác thực bằng HMAC thay cho JWT.
 *
 * Nhận body dạng byte[] (ByteArrayHttpMessageConverter, không qua Jackson) để verify chữ ký trên
 * đúng bytes SePay đã ký; chỉ parse JSON SAU khi verify. Response KHÔNG bọc ApiResponse:
 * SePay chỉ coi là thành công khi nhận 200 + {"success": true}. Mọi trường hợp đã nhận/cố ý bỏ
 * qua → 200 để SePay ngừng retry; sai chữ ký → 401; lỗi bất ngờ → 5xx (GlobalExceptionHandler)
 * để SePay retry.
 */
@RestController
@RequestMapping("/api/v1/billing/webhooks")
@RequiredArgsConstructor
public class SepayWebhookController {

    private final SepayWebhookService sepayWebhookService;

    @PostMapping("/sepay")
    public ResponseEntity<Map<String, Object>> sepay(
            @RequestBody(required = false) byte[] rawBody,
            @RequestHeader(value = "X-SePay-Signature", required = false) String signature,
            @RequestHeader(value = "X-SePay-Timestamp", required = false) String timestamp) {
        if (!sepayWebhookService.verifySignature(rawBody, signature, timestamp)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("success", false, "message", "invalid signature"));
        }
        sepayWebhookService.handle(rawBody);
        return ResponseEntity.ok(Map.of("success", true));
    }
}
