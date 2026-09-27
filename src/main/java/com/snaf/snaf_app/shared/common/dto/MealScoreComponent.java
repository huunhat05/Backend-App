package com.snaf.snaf_app.shared.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 1 dòng breakdown của {@link MealScore} — xem MealScoreCalculator. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealScoreComponent {
    private String key;
    private String label;
    private int points;
    private int max;
}
