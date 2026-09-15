package com.snaf.snaf_app.shared.common.enums;

import lombok.Getter;

/** Mục tiêu cân nặng — điều chỉnh calo TDEE trước khi làm tròn (xem NutritionTargetCalculator). */
@Getter
public enum Goal {
    LOSE(-500),
    MAINTAIN(0),
    GAIN(300);

    private final int calorieAdjustment;

    Goal(int calorieAdjustment) {
        this.calorieAdjustment = calorieAdjustment;
    }
}
