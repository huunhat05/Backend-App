package com.snaf.snaf_app.modules.billing.dto.response;

import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 1 đơn thanh toán cho admin. createdAt là giờ UTC (BaseEntity); expiresAt/paidAt/canceledAt
 * là giờ VN. amountDiff chỉ có khi trả về làm gợi ý gán cho giao dịch (= tiền giao dịch − giá đơn).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AdminPaymentOrderResponse {

    private UUID id;
    private String orderCode;
    private UUID accountId;
    private String email;
    private String fullName;

    private BillingCycle cycle;
    private long amount;
    private int days;
    private PaymentOrderStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
    private LocalDateTime paidAt;
    private LocalDateTime canceledAt;
    private Long sepayTransactionId;

    private Long amountDiff;
}
