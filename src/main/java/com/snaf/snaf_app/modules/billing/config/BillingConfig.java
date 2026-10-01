package com.snaf.snaf_app.modules.billing.config;

import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cấu hình thanh toán — xem app.billing trong application.yaml. Giá/số ngày CHỈ nằm ở server,
 * client không bao giờ gửi amount. Thông tin SePay/tài khoản nhận lấy từ .env (SEPAY_*).
 */
@Getter
@Component
public class BillingConfig {

    @Value("${app.billing.plans.monthly.amount:69000}")
    private long monthlyAmount;
    @Value("${app.billing.plans.monthly.days:30}")
    private int monthlyDays;
    @Value("${app.billing.plans.yearly.amount:559000}")
    private long yearlyAmount;
    @Value("${app.billing.plans.yearly.days:365}")
    private int yearlyDays;

    /** Thời gian sống của 1 phiên checkout (QR). */
    @Value("${app.billing.checkout-ttl-minutes:15}")
    private int checkoutTtlMinutes;
    /** Số đơn MỚI tối đa mỗi account tạo trong 1 giờ (tái sử dụng đơn cũ không tính). */
    @Value("${app.billing.max-checkouts-per-hour:5}")
    private int maxCheckoutsPerHour;

    /** Secret HMAC của webhook SePay. Để trống → mọi webhook bị từ chối (fail-closed). */
    @Value("${app.billing.sepay.webhook-secret:}")
    private String sepayWebhookSecret;
    /** Lệch tối đa giữa X-SePay-Timestamp và giờ server (chống replay). */
    @Value("${app.billing.sepay.webhook-tolerance-seconds:300}")
    private long sepayWebhookToleranceSeconds;
    /** Mã ngân hàng theo SePay (vd VietinBank) — dùng cho qr.sepay.vn và hiển thị. */
    @Value("${app.billing.sepay.bank-code:}")
    private String sepayBankCode;
    /** NAPAS BIN của ngân hàng nhận (VietinBank = 970415) — dùng trong VietQR EMVCo. */
    @Value("${app.billing.sepay.bank-bin:970415}")
    private String sepayBankBin;
    @Value("${app.billing.sepay.account-number:}")
    private String sepayAccountNumber;
    @Value("${app.billing.sepay.account-name:}")
    private String sepayAccountName;

    public long amountOf(BillingCycle cycle) {
        return cycle == BillingCycle.YEARLY ? yearlyAmount : monthlyAmount;
    }

    public int daysOf(BillingCycle cycle) {
        return cycle == BillingCycle.YEARLY ? yearlyDays : monthlyDays;
    }

    /** Đủ thông tin tài khoản nhận để tạo QR hay chưa. */
    public boolean isBankConfigured() {
        return notBlank(sepayAccountNumber) && notBlank(sepayBankBin) && notBlank(sepayBankCode);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
