package com.snaf.snaf_app.modules.billing.services;

import com.snaf.snaf_app.modules.billing.dto.request.CheckoutRequest;
import com.snaf.snaf_app.modules.billing.dto.response.CheckoutSessionResponse;

import java.util.UUID;

public interface CheckoutService {

    /** Tạo (hoặc tái sử dụng đơn PENDING còn hạn cùng cycle) phiên checkout chuyển khoản QR. */
    CheckoutSessionResponse createCheckout(UUID accountId, CheckoutRequest request);

    /** Trạng thái phiên của chính user (không phải chủ → 404). PENDING quá hạn → EXPIRED. */
    CheckoutSessionResponse getCheckout(UUID accountId, UUID checkoutId);

    /** Hủy phiên: PENDING → CANCELED; trạng thái khác giữ nguyên (idempotent). */
    CheckoutSessionResponse cancelCheckout(UUID accountId, UUID checkoutId);
}
