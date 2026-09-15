package com.snaf.snaf_app.shared.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Tổng calo/macro — dùng chung cho MealItemResponse, MealResponse.totals và
 * NutritionDayResponse.totals (B2). Kcal/gram làm tròn 1 chữ số thập phân theo quy ước chung.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MacroTotals {

    private Double calories;
    private Double proteinG;
    private Double fatG;
    private Double carbsG;

    public static MacroTotals zero() {
        return MacroTotals.builder()
                .calories(0.0)
                .proteinG(0.0)
                .fatG(0.0)
                .carbsG(0.0)
                .build();
    }

    /** Cộng dồn 2 tổng macro, làm tròn kết quả tới 1 chữ số thập phân. */
    public MacroTotals plus(MacroTotals other) {
        return MacroTotals.builder()
                .calories(round1(nz(this.calories) + nz(other.calories)))
                .proteinG(round1(nz(this.proteinG) + nz(other.proteinG)))
                .fatG(round1(nz(this.fatG) + nz(other.fatG)))
                .carbsG(round1(nz(this.carbsG) + nz(other.carbsG)))
                .build();
    }

    private static double nz(Double v) {
        return v != null ? v : 0.0;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
