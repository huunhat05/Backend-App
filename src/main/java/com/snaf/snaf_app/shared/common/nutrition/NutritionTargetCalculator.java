package com.snaf.snaf_app.shared.common.nutrition;

import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Period;

/**
 * Tính tuổi + mục tiêu dinh dưỡng hàng ngày (Mifflin-St Jeor) — component tái sử dụng
 * DUY NHẤT cho cả GET /profile (B1) và GET /nutrition (B2), tránh lặp công thức ở 2 nơi.
 *
 * Công thức (xem contract):
 * - Tuổi = số năm tròn từ dob tới "hôm nay" (zone Asia/Ho_Chi_Minh, xem DateUtils).
 * - BMR = 10×weightKg + 6.25×heightCm − 5×age + s (s theo Gender.bmrOffset).
 * - TDEE = BMR × ActivityLevel.multiplier.
 * - calories = TDEE + Goal.calorieAdjustment, sàn tối thiểu 1200, làm tròn tới bội số 10 gần nhất.
 * - proteinG = 1.8×weightKg.
 * - fatG = calories×0.25/9.
 * - carbsG = max(0, (calories − proteinG×4 − fatG×9) / 4).
 * - Gram (protein/fat/carbs) làm tròn số nguyên ở bước cuối cùng khi trả response.
 */
@Component
public class NutritionTargetCalculator {

    private static final double MIN_CALORIES = 1200.0;
    private static final double CALORIE_ROUND_STEP = 10.0;

    /** Tuổi tròn năm tính tới "hôm nay" theo zone server (Asia/Ho_Chi_Minh). */
    public int calculateAge(LocalDate dob) {
        return Period.between(dob, DateUtils.today()).getYears();
    }

    public TargetsResponse calculate(LocalDate dob,
                                      Gender gender,
                                      double heightCm,
                                      double weightKg,
                                      ActivityLevel activityLevel,
                                      Goal goal) {
        int age = calculateAge(dob);

        double bmr = 10 * weightKg + 6.25 * heightCm - 5 * age + gender.getBmrOffset();
        double tdee = bmr * activityLevel.getMultiplier();
        double rawCalories = Math.max(MIN_CALORIES, tdee + goal.getCalorieAdjustment());
        long calories = Math.round(rawCalories / CALORIE_ROUND_STEP) * (long) CALORIE_ROUND_STEP;

        double proteinG = 1.8 * weightKg;
        double fatG = calories * 0.25 / 9.0;
        double carbsG = Math.max(0.0, (calories - proteinG * 4 - fatG * 9) / 4.0);

        return TargetsResponse.builder()
                .calories((int) calories)
                .proteinG((int) Math.round(proteinG))
                .fatG((int) Math.round(fatG))
                .carbsG((int) Math.round(carbsG))
                .build();
    }
}
