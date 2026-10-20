package com.snaf.snaf_app.modules.admin.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * GET /api/v1/admin/dashboard/revenue — mọi số tiền là VND.
 *
 * revenue          : tổng GIÁ các đơn PAID trong kỳ (theo ngày thanh toán, lịch VN) — "doanh thu thành công".
 *                    Đơn admin gán tay chấp nhận nhận thiếu (acceptUnderpaid) vẫn tính đủ giá đơn.
 * cashReceived     : tiền thực vào tài khoản theo ngày giao dịch (kể cả chưa khớp/chuyển dư/trùng,
 *                    trừ giao dịch admin đánh dấu DISMISSED); cashRefunded: tiền đã hoàn theo ngày ghi
 *                    nhận hoàn; cashNet = received − refunded.
 * aiCostVnd        : chi phí Gemini trong kỳ; netRevenue = revenue − aiCostVnd.
 * checkout         : đơn TẠO trong kỳ theo trạng thái hiện tại; paidRate = paid / created (%).
 * revenueChangePercent: so với kỳ liền trước cùng độ dài (null nếu kỳ trước = 0).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardRevenueResponse {

    private LocalDate from;
    private LocalDate to;

    private long revenue;
    private long paidOrders;
    private long payingUsers;
    /** revenue / payingUsers (VND/user), null nếu không có user trả tiền. */
    private Long arppu;

    private long previousRevenue;
    private long previousPaidOrders;
    private BigDecimal revenueChangePercent;

    private long newPayingUsers;
    private long renewalOrders;

    private long cashReceived;
    private long cashRefunded;
    private long cashNet;

    private BigDecimal aiCostVnd;
    private BigDecimal netRevenue;

    private List<CycleItem> byCycle;
    private Checkout checkout;
    private List<DailyItem> daily;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class CycleItem {
        private String cycle;
        private long orders;
        private long revenue;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Checkout {
        private long created;
        private long paid;
        private long expired;
        private long canceled;
        private long pending;
        private BigDecimal paidRate;
        /** Trạng thái → số đơn (đủ PENDING/PAID/EXPIRED/CANCELED). */
        private Map<String, Long> byStatus;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DailyItem {
        private LocalDate date;
        private long orders;
        private long revenue;
    }
}
