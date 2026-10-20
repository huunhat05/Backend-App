package com.snaf.snaf_app.modules.billing.enums;

/**
 * Cách admin đã xử lý tay 1 giao dịch cần đối soát (null = chưa xử lý):
 * MANUAL_MATCHED — gán vào đơn → đơn PAID + cấp Pro;
 * REFUNDED       — đã chuyển trả tiền qua app ngân hàng (SePay không chuyển tiền ra được);
 * DISMISSED      — bỏ qua (giao dịch không liên quan app, đã xử lý ngoài hệ thống...).
 */
public enum PaymentResolution {
    MANUAL_MATCHED,
    REFUNDED,
    DISMISSED
}
