package com.snaf.snaf_app.modules.nutrition.dto.response;

import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/**
 * GET /nutrition/month?month=yyyy-MM response — tổng quan dinh dưỡng theo tháng.
 * `days` LUÔN đủ mọi ngày của tháng theo thứ tự tăng dần (ngày chưa ghi gì → totals = 0,
 * mealCount = 0) để client vẽ lịch mà không phải tự lấp chỗ trống.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NutritionMonthResponse {

    /** Tháng dạng yyyy-MM. */
    private String month;
    private TargetsResponse targets;

    /** Số ngày có ghi ít nhất 1 món (không tính ngày bị khóa). */
    private int loggedDays;

    /** Tổng cả tháng, chỉ cộng các ngày xem được. */
    private MacroTotals totals;

    /** Trung bình mỗi ngày CÓ GHI (chia cho loggedDays); 0 khi chưa ghi ngày nào. */
    private MacroTotals average;

    private List<DaySummary> days;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DaySummary {

        private LocalDate date;

        /** null khi locked. */
        private MacroTotals totals;

        /** Số bữa có món trong ngày (0-4). */
        private int mealCount;
        private Double weightKg;

        /** true = ngoài phạm vi lịch sử của gói Free → không trả dữ liệu. */
        private boolean locked;
    }
}
