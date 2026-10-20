package com.snaf.snaf_app.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

/** GET /api/v1/admin/payments/orders/{orderCode} — đơn + mọi giao dịch đã gắn vào đơn. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AdminPaymentOrderDetailResponse {

    private AdminPaymentOrderResponse order;
    private List<AdminPaymentTransactionResponse> transactions;
}
