package com.snaf.snaf_app.modules.billing.enums;

/**
 * Trạng thái phiên checkout. EXPIRED/CANCELED vẫn có thể chuyển sang PAID nếu tiền về muộn
 * (user thật sự đã chuyển khoản → vẫn cấp Pro).
 */
public enum PaymentOrderStatus {
    PENDING,
    PAID,
    EXPIRED,
    CANCELED
}
