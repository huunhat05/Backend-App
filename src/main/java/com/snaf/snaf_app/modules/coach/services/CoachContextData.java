package com.snaf.snaf_app.modules.coach.services;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;

import java.time.LocalDate;
import java.util.List;

/** Dữ liệu thô (đã truy vấn xong) để {@link CoachContextBuilder} dựng context text cho Gemini. */
public record CoachContextData(
        LocalDate today,
        Gender gender,
        Integer age,
        Double heightCm,
        Double weightKg,
        Goal goal,
        ActivityLevel activityLevel,
        TargetsResponse targets,
        List<TodayMeal> todayMeals,
        MacroTotals todayTotals,
        List<DaySummary> last7Days,
        List<RequestedDay> requestedDays,
        List<WeightEntry> recentWeights
) {
    public record TodayMeal(MealType mealType, List<String> itemNames, MacroTotals totals) {
    }

    /** 1 ngày trong 7 ngày gần nhất: tổng + tên các món đã ăn (rỗng nếu không ghi). */
    public record DaySummary(LocalDate date, MacroTotals totals, List<String> itemNames) {
    }

    /**
     * Ngày người dùng nhắc đích danh trong tin nhắn (xem {@link CoachDateParser}).
     * locked = ngoài phạm vi lịch sử của gói Free → không kèm dữ liệu.
     */
    public record RequestedDay(LocalDate date, boolean locked, List<TodayMeal> meals, MacroTotals totals) {
    }

    public record WeightEntry(LocalDate date, double weightKg) {
    }
}
