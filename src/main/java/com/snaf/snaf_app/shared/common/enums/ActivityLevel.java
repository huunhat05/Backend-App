package com.snaf.snaf_app.shared.common.enums;

import lombok.Getter;

/** Mức độ vận động — hệ số nhân TDEE = BMR × multiplier (Mifflin-St Jeor). */
@Getter
public enum ActivityLevel {
    SEDENTARY(1.2),
    LIGHT(1.375),
    MODERATE(1.55),
    ACTIVE(1.725),
    VERY_ACTIVE(1.9);

    private final double multiplier;

    ActivityLevel(double multiplier) {
        this.multiplier = multiplier;
    }
}
