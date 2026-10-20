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
 * GET /api/v1/admin/dashboard/users.
 *
 * "User mới" = account đã kích hoạt (không tính UNVERIFIED — đăng ký bỏ dở OTP).
 * "Hoạt động" = có ghi bữa ăn/món/cân nặng, dùng AI phân tích ảnh hoặc chat AI Coach (không tính
 * chỉ mở app xem). dau/wau/mau tính tới lúc gọi API: 24h / 7 ngày / 30 ngày gần nhất.
 * stickiness = dau / mau (%).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DashboardUsersResponse {

    private LocalDate from;
    private LocalDate to;

    private long totalAccounts;
    /** ACTIVE / UNVERIFIED / LOCKED → số account. */
    private Map<String, Long> byStatus;
    private long googleAccounts;
    private long emailAccounts;

    private long newUsers;
    private long previousNewUsers;
    private BigDecimal newUsersChangePercent;

    private long dau;
    private long wau;
    private long mau;
    private BigDecimal stickiness;

    private List<DailyItem> daily;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DailyItem {
        private LocalDate date;
        private long newUsers;
        private long activeUsers;
    }
}
