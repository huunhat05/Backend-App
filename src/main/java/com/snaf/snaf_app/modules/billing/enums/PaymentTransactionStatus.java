package com.snaf.snaf_app.modules.billing.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Kết quả xử lý 1 giao dịch webhook SePay:
 * MATCHED   — khớp đơn, đã cấp Pro;
 * UNMATCHED — tiền vào nhưng không tìm thấy mã đơn hợp lệ (cần đối soát tay);
 * UNDERPAID — khớp đơn nhưng chuyển thiếu tiền, KHÔNG cấp Pro (cần xử lý tay);
 * DUPLICATE — khớp đơn đã PAID trước đó (chuyển trùng) → cần hoàn tiền;
 * OVERPAID  — khớp đơn, ĐÃ cấp Pro nhưng chuyển dư → cần hoàn phần dư;
 * IGNORED   — tiền ra hoặc sai tài khoản nhận.
 */
public enum PaymentTransactionStatus {
    MATCHED,
    UNMATCHED,
    UNDERPAID,
    DUPLICATE,
    OVERPAID,
    IGNORED;

    /** Các trạng thái cần admin đối soát tay (khi chưa có resolution). */
    public static final Set<PaymentTransactionStatus> NEEDS_ACTION =
            EnumSet.of(UNMATCHED, UNDERPAID, DUPLICATE, OVERPAID);

    public boolean needsAction() {
        return NEEDS_ACTION.contains(this);
    }
}
