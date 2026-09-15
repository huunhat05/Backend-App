package com.snaf.snaf_app.shared.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Mục tiêu dinh dưỡng hàng ngày tính từ hồ sơ sức khỏe (B1 công thức Mifflin-St Jeor).
 * Dùng chung cho ProfileResponse.targets và NutritionDayResponse.targets (B2) — xem
 * {@link com.snaf.snaf_app.shared.common.nutrition.NutritionTargetCalculator}.
 * Gram làm tròn số nguyên (trả dạng number) theo quy ước chung — khác MacroTotals
 * (1 chữ số thập phân, dùng cho macro món ăn thực tế).
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TargetsResponse {

    private Integer calories;
    private Integer proteinG;
    private Integer fatG;
    private Integer carbsG;
}
