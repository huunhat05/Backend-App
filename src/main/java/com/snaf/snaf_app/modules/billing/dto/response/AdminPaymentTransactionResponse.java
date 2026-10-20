package com.snaf.snaf_app.modules.billing.dto.response;

import com.snaf.snaf_app.modules.billing.enums.PaymentResolution;
import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 1 giao dịch SePay cho admin. needsAction = status cần đối soát VÀ chưa có resolution.
 * transactionDate/resolvedAt là giờ VN, createdAt là giờ UTC (lúc nhận webhook).
 * rawPayload chỉ trả ở API chi tiết (GET /transactions/{id}).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AdminPaymentTransactionResponse {

    private UUID id;
    private Long sepayId;
    private PaymentTransactionStatus status;
    private boolean needsAction;

    private long amount;
    private String content;
    private String gateway;
    private String referenceCode;
    private LocalDateTime transactionDate;
    private LocalDateTime createdAt;

    /** Đơn đã khớp/gán (nếu có). */
    private UUID orderId;
    private String orderCode;
    private Long orderAmount;
    private UUID accountId;
    private String email;

    private PaymentResolution resolution;
    private Long refundedAmount;
    private UUID resolvedBy;
    private String resolvedByEmail;
    private LocalDateTime resolvedAt;
    private String resolutionNote;

    private String rawPayload;
}
