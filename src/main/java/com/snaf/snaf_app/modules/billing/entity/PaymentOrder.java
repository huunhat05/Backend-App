package com.snaf.snaf_app.modules.billing.entity;

import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentMethod;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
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
 * 1 phiên checkout chuyển khoản. amount/days chốt tại thời điểm tạo đơn (đổi giá sau đó không
 * ảnh hưởng đơn cũ). expiresAt/paidAt/canceledAt theo giờ VN (giống EntitlementServiceImpl).
 */
@Entity
@Table(name = "payment_orders")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class PaymentOrder extends BaseEntity {

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    /** "SNAF" + 8 ký tự — nằm trong nội dung chuyển khoản để webhook khớp đơn. */
    @Column(name = "order_code", nullable = false, unique = true, length = 20)
    private String orderCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "cycle", nullable = false, length = 20)
    private BillingCycle cycle;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 20)
    private PaymentMethod method;

    /** VND. */
    @Column(name = "amount", nullable = false)
    private long amount;

    /** Giá gốc trước khuyến mãi (VND). NULL ở đơn cũ → coi bằng amount. */
    @Column(name = "original_amount")
    private Long originalAmount;

    /** Mã khuyến mãi đã áp dụng (null nếu không có). */
    @Column(name = "promo_code", length = 50)
    private String promoCode;

    /** Số ngày Pro được cấp khi thanh toán thành công. */
    @Column(name = "days", nullable = false)
    private int days;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentOrderStatus status;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "sepay_transaction_id")
    private Long sepayTransactionId;
}
