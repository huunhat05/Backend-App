package com.snaf.snaf_app.shared.common.nutrition;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.FoodFlag;
import com.snaf.snaf_app.shared.common.enums.Goal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MealScoreCalculatorTest {

    private static final TargetsResponse DAY_TARGETS = TargetsResponse.builder()
            .calories(2000).proteinG(120).fatG(56).carbsG(220).build();

    private static MacroTotals macro(double cal, double p, double f, double c) {
        return MacroTotals.builder().calories(cal).proteinG(p).fatG(f).carbsG(c).build();
    }

    @Test
    @DisplayName("null targets/mealType -> null (caller phải tự kiểm tra trước)")
    void nullInputs() {
        assertThat(MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN, null, macro(500, 30, 15, 50), Set.of())).isNull();
        assertThat(MealScoreCalculator.calculate(null, Goal.MAINTAIN, DAY_TARGETS, macro(500, 30, 15, 50), Set.of())).isNull();
    }

    @Test
    @DisplayName("Bữa ăn cân đối hoàn hảo với ngân sách + tỷ lệ target -> điểm cao, grade A/B")
    void perfectMeal() {
        // LUNCH budget = 35% of day: 700 kcal, 42g protein.
        // Macro ratio giống hệt target: P120*4=480,F56*9=504,C220*4=880 tổng=1864
        // -> tỷ lệ P 25.75%, F 27.04%, C 47.21%. Scale xuống calo bữa 700: p=700*0.2575/4=45.06g...
        double targetProteinRatio = (120 * 4) / 1864.0;
        double targetFatRatio = (56 * 9) / 1864.0;
        double targetCarbsRatio = (220 * 4) / 1864.0;
        double mealCalories = 700;
        double p = mealCalories * targetProteinRatio / 4;
        double f = mealCalories * targetFatRatio / 9;
        double c = mealCalories * targetCarbsRatio / 4;

        MealScore score = MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN, DAY_TARGETS, macro(mealCalories, p, f, c), Set.of());

        assertThat(score).isNotNull();
        assertThat(score.getBreakdown()).hasSize(4);
        assertThat(score.getBreakdown().get(0).getKey()).isEqualTo("CALORIES");
        assertThat(score.getBreakdown().get(0).getPoints()).isEqualTo(40);
        assertThat(score.getBreakdown().get(1).getKey()).isEqualTo("MACRO_BALANCE");
        assertThat(score.getBreakdown().get(1).getPoints()).isGreaterThanOrEqualTo(29);
        assertThat(score.getValue()).isGreaterThanOrEqualTo(85);
        assertThat(score.getGrade()).isEqualTo("A");
    }

    @Test
    @DisplayName("Bữa ăn rỗng (0 calo) -> điểm thấp mọi thành phần, KHÔNG lỗi chia 0")
    void zeroMacros() {
        MealScore score = MealScoreCalculator.calculate(MealType.SNACK, Goal.MAINTAIN, DAY_TARGETS, macro(0, 0, 0, 0), Set.of());

        assertThat(score).isNotNull();
        assertThat(score.getValue()).isBetween(0, 20);
        assertThat(score.getBreakdown()).extracting("points").allSatisfy(p -> assertThat((int) p).isGreaterThanOrEqualTo(0));
        assertThat(score.getGrade()).isEqualTo("F");
    }

    @Nested
    @DisplayName("Bất đối xứng theo goal")
    class GoalAsymmetry {

        @Test
        @DisplayName("LOSE: vượt calo bị phạt nặng hơn thiếu calo")
        void losePenalizesExcessMore() {
            // BREAKFAST budget = 25% * 2000 = 500 kcal
            MealScore over = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.LOSE, DAY_TARGETS, macro(700, 20, 15, 60), Set.of());
            MealScore under = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.LOSE, DAY_TARGETS, macro(300, 20, 15, 60), Set.of());

            int overCaloriePoints = over.getBreakdown().get(0).getPoints();
            int underCaloriePoints = under.getBreakdown().get(0).getPoints();
            assertThat(overCaloriePoints).isLessThan(underCaloriePoints);
        }

        @Test
        @DisplayName("GAIN: thiếu calo bị phạt nặng hơn vượt calo")
        void gainPenalizesDeficitMore() {
            MealScore over = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.GAIN, DAY_TARGETS, macro(700, 20, 15, 60), Set.of());
            MealScore under = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.GAIN, DAY_TARGETS, macro(300, 20, 15, 60), Set.of());

            int overCaloriePoints = over.getBreakdown().get(0).getPoints();
            int underCaloriePoints = under.getBreakdown().get(0).getPoints();
            assertThat(underCaloriePoints).isLessThan(overCaloriePoints);
        }

        @Test
        @DisplayName("MAINTAIN: phạt như nhau 2 chiều (cùng độ lệch tuyệt đối)")
        void maintainSymmetric() {
            MealScore over = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.MAINTAIN, DAY_TARGETS, macro(600, 20, 15, 60), Set.of());
            MealScore under = MealScoreCalculator.calculate(MealType.BREAKFAST, Goal.MAINTAIN, DAY_TARGETS, macro(400, 20, 15, 60), Set.of());

            // budget = 500, cả 2 lệch 20% -> điểm bằng nhau
            assertThat(over.getBreakdown().get(0).getPoints()).isEqualTo(under.getBreakdown().get(0).getPoints());
        }
    }

    @Nested
    @DisplayName("QUALITY theo flags")
    class QualityFlags {

        @Test
        @DisplayName("Flags tích cực tăng điểm QUALITY, không vượt max 15")
        void positiveFlagsIncreasePoints() {
            Set<FoodFlag> flags = EnumSet.of(FoodFlag.VEGETABLES, FoodFlag.LEAN_PROTEIN, FoodFlag.FRUIT);
            MealScore score = MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN, DAY_TARGETS, macro(500, 30, 15, 50), flags);

            int qualityPoints = score.getBreakdown().get(3).getPoints();
            assertThat(qualityPoints).isEqualTo(14); // 8 base + 3*2
            assertThat(qualityPoints).isLessThanOrEqualTo(15);
            assertThat(score.getHighlights()).isNotEmpty();
        }

        @Test
        @DisplayName("Flags tiêu cực giảm điểm QUALITY, không âm")
        void negativeFlagsDecreasePointsClampedAtZero() {
            Set<FoodFlag> flags = EnumSet.of(FoodFlag.FRIED, FoodFlag.HIGH_SUGAR, FoodFlag.SUGARY_DRINK, FoodFlag.PROCESSED_MEAT, FoodFlag.HIGH_SODIUM);
            MealScore score = MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN, DAY_TARGETS, macro(500, 30, 15, 50), flags);

            int qualityPoints = score.getBreakdown().get(3).getPoints();
            assertThat(qualityPoints).isEqualTo(0); // 8 - 4*3 = -4 -> kẹp 0
            assertThat(score.getImprovements()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
        }
    }

    @Test
    @DisplayName("highlights/improvements tối đa 3 câu mỗi loại")
    void highlightsAndImprovementsCappedAtThree() {
        Set<FoodFlag> manyPositive = EnumSet.of(FoodFlag.VEGETABLES, FoodFlag.LEAN_PROTEIN, FoodFlag.WHOLE_GRAIN, FoodFlag.FRUIT);
        MealScore score = MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN, DAY_TARGETS, macro(700, 45, 21, 76), manyPositive);

        assertThat(score.getHighlights()).hasSizeLessThanOrEqualTo(3);
        assertThat(score.getImprovements()).hasSizeLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("Grade boundaries")
    void gradeBoundaries() {
        assertThat(MealScoreCalculator.calculate(MealType.LUNCH, Goal.MAINTAIN,
                TargetsResponse.builder().calories(2000).proteinG(120).fatG(56).carbsG(220).build(),
                macro(0, 0, 0, 0), Set.of()).getGrade()).isEqualTo("F");
    }
}
