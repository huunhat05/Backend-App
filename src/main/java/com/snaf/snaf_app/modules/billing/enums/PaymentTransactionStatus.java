package com.snaf.snaf_app.modules.billing.enums;

/**
 * Kết quả xử lý 1 giao dịch webhook SePay:
 * MATCHED   — khớp đơn, đã cấp Pro;
 * UNMATCHED — tiền vào nhưng không tìm thấy mã đơn hợp lệ (cần đối soát tay);
 * UNDERPAID — khớp đơn nhưng chuyển thiếu tiền, KHÔNG cấp Pro (cần xử lý tay);
 * IGNORED   — tiền ra, sai tài khoản nhận, hoặc đơn đã PAID trước đó (chuyển trùng).
 */
public enum PaymentTransactionStatus {
    MATCHED,
    UNMATCHED,
    UNDERPAID,
    IGNORED
}
