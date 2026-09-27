package com.snaf.snaf_app.shared.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Kết quả chấm điểm 1 bữa ăn — xem
 * {@link com.snaf.snaf_app.shared.common.nutrition.MealScoreCalculator} cho công thức chi tiết.
 * Dùng cho FoodAnalysisResponse.score (POST /meals/analyze) và POST /meals/score.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealScore {

    /** 0–100, tổng điểm 4 thành phần trong breakdown. */
    private int value;

    /** A ≥ 85, B ≥ 70, C ≥ 55, D ≥ 40, F < 40 (xem MealScoreCalculator#grade). */
    private String grade;

    /** Luôn đủ 4 phần tử, đúng thứ tự CALORIES, MACRO_BALANCE, PROTEIN, QUALITY. */
    private List<MealScoreComponent> breakdown;

    /** 0–3 câu ngắn, điểm tốt của bữa ăn (rule-based, không phải AI). */
    private List<String> highlights;

    /** 0–3 câu ngắn, điểm cần cải thiện (rule-based, không phải AI). */
    private List<String> improvements;

    /** Ngân sách calo của bữa này = round(targets.calories × mealBudgetShare(mealType)). */
    private int mealBudgetCalories;

    /** "AI" nếu thành phần QUALITY dùng điểm AI, "RULE" nếu dùng công thức theo flags. */
    private String qualitySource;
}
