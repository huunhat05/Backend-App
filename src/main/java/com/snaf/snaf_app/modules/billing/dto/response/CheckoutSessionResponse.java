package com.snaf.snaf_app.modules.billing.dto.response;

import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentMethod;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Phiên checkout chuyển khoản QR — dùng chung cho POST/GET/DELETE /billing/checkout.
 * expiresAt/serverTime theo giờ VN; FE nên đếm ngược theo expiresInSeconds (không phụ thuộc
 * đồng hồ máy). qrPayload là chuỗi VietQR để FE tự vẽ QR; qrImageUrl là ảnh QR dự phòng của SePay.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CheckoutSessionResponse {
    private String id;
    private BillingCycle cycle;
    private PaymentMethod method;
    /** VND. */
    private long amount;
    /** Giá gốc trước khuyến mãi (= amount nếu không giảm). */
    private long originalAmount;
    /** % giảm đã áp dụng (0 nếu không có). */
    private int discountPercent;
    private LocalDateTime expiresAt;
    /** Số giây còn lại tới expiresAt (0 nếu đã hết hạn). */
    private long expiresInSeconds;
    private LocalDateTime serverTime;
    private String qrPayload;
    private String qrImageUrl;
    private String bankName;
    private String accountNumber;
    private String accountName;
    /** Nội dung CK bắt buộc: "SEVQR SNAFxxxxxxxx". */
    private String transferNote;
    private PaymentOrderStatus status;
    /** Thời điểm ghi nhận thanh toán (null nếu chưa PAID). */
    private LocalDateTime paidAt;
}
