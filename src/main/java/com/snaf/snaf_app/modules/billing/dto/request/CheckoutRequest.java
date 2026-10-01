package com.snaf.snaf_app.modules.billing.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * POST /billing/checkout. Nhận String thô (không dùng enum) để giá trị lạ trả đúng mã lỗi
 * invalid_billing_cycle / payment_method_unsupported thay vì invalid_format chung chung.
 * KHÔNG có amount — giá do server quyết định theo cycle.
 */
@Getter
@Setter
public class CheckoutRequest {
    @NotBlank
    @Size(max = 20)
    private String cycle;

    @NotBlank
    @Size(max = 20)
    private String method;
}
