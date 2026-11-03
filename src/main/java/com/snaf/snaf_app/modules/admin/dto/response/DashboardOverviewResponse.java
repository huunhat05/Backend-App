package com.snaf.snaf_app.modules.admin.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * GET /api/v1/admin/dashboard/overview — số liệu nhanh cho trang chủ admin + badge cần xử lý.
 * "Hôm nay"/"tháng này" theo lịch VN.
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardOverviewResponse {

    private LocalDate today;

    private long revenueToday;
    /** Số đơn PAID hôm nay (theo ngày thanh toán, giờ VN). */
    private long paidOrdersToday;
    private long revenueThisMonth;
    private long paidOrdersThisMonth;

    private long activePro;
    private long activePaying;

    private long newUsersToday;
    private long dau;

    /** Đơn PENDING còn hạn (user đang ở màn QR). */
    private long pendingOrders;

    /** Badge đối soát: giao dịch cần xử lý tay chưa resolve (mọi thời điểm). */
    private long reconciliationCount;
    private long reconciliationAmount;

    private long reviewCount;
    private BigDecimal reviewAverage;
    /** Đánh giá 1–2 sao trong 7 ngày gần nhất. */
    private long negativeReviewsLast7Days;
}
