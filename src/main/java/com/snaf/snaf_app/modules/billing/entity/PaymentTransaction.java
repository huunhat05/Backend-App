package com.snaf.snaf_app.modules.billing.entity;

import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Nhật ký giao dịch nhận từ webhook SePay — sepayId UNIQUE để chống xử lý trùng khi SePay retry.
 * Lưu cả raw payload để đối soát tay (giao dịch UNMATCHED/UNDERPAID).
 */
@Entity
@Table(name = "payment_transactions")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class PaymentTransaction extends BaseEntity {

    /** id giao dịch phía SePay. */
    @Column(name = "sepay_id", nullable = false, unique = true)
    private Long sepayId;

    /** Đơn khớp được (null nếu không khớp). */
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "gateway", length = 100)
    private String gateway;

    @Column(name = "transfer_type", length = 10)
    private String transferType;

    /** VND. */
    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "account_number", length = 50)
    private String accountNumber;

    @Column(name = "reference_code", length = 100)
    private String referenceCode;

    /** Giờ giao dịch do SePay gửi (giờ VN, "yyyy-MM-dd HH:mm:ss"). */
    @Column(name = "transaction_date")
    private LocalDateTime transactionDate;

    @Column(name = "raw_payload", nullable = false, columnDefinition = "TEXT")
    private String rawPayload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentTransactionStatus status;
}
