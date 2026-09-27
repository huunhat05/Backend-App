package com.snaf.snaf_app.modules.coach.services;

import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Dựng context (tiếng Việt, gọn) mô tả hồ sơ + nhật ký dinh dưỡng của user để gửi cho Gemini
 * làm system context cho AI Coach — xem contract mục 3. Class THUẦN (không Spring), dễ unit
 * test độc lập với DB.
 */
public final class CoachContextBuilder {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM");

    private CoachContextBuilder() {
    }

    public static String build(CoachContextData data) {
        StringBuilder sb = new StringBuilder();
        sb.append("THÔNG TIN NGƯỜI DÙNG:\n");
        appendProfile(sb, data);
        sb.append("\nHÔM NAY:\n");
        appendToday(sb, data);
        sb.append("\n7 NGÀY GẦN NHẤT (calo ăn/mục tiêu):\n");
        appendLast7Days(sb, data);
        sb.append("\nCÂN NẶNG GẦN ĐÂY:\n");
        appendWeights(sb, data);
        return sb.toString();
    }

    private static void appendProfile(StringBuilder sb, CoachContextData data) {
        sb.append("- Giới tính: ").append(vi(data.gender())).append(", tuổi: ").append(orDash(data.age()))
                .append(", cao: ").append(orDash(data.heightCm())).append("cm, nặng: ")
                .append(orDash(data.weightKg())).append("kg\n");
        sb.append("- Mục tiêu: ").append(vi(data.goal())).append(", mức vận động: ").append(vi(data.activityLevel())).append("\n");
        TargetsResponse t = data.targets();
        if (t != null) {
            sb.append("- Mục tiêu dinh dưỡng/ngày: ").append(orDash(t.getCalories())).append(" kcal, đạm ")
                    .append(orDash(t.getProteinG())).append("g, béo ").append(orDash(t.getFatG()))
                    .append("g, carbs ").append(orDash(t.getCarbsG())).append("g\n");
        }
    }

    private static void appendToday(StringBuilder sb, CoachContextData data) {
        List<CoachContextData.TodayMeal> meals = data.todayMeals();
        if (meals == null || meals.isEmpty()) {
            sb.append("- Chưa ghi bữa ăn nào\n");
        } else {
            for (CoachContextData.TodayMeal m : meals) {
                if (m.itemNames() == null || m.itemNames().isEmpty()) {
                    continue;
                }
                sb.append("- ").append(m.mealType()).append(": ").append(String.join(", ", m.itemNames()))
                        .append(" (").append(formatCalories(m.totals())).append(" kcal)\n");
            }
        }
        if (data.todayTotals() != null && data.targets() != null) {
            sb.append("- Tổng hôm nay: ").append(formatCalories(data.todayTotals())).append("/")
                    .append(orDash(data.targets().getCalories())).append(" kcal, đạm ")
                    .append(formatGram(data.todayTotals() != null ? data.todayTotals().getProteinG() : null))
                    .append("/").append(orDash(data.targets().getProteinG())).append("g\n");
        }
    }

    private static void appendLast7Days(StringBuilder sb, CoachContextData data) {
        List<CoachContextData.DaySummary> days = data.last7Days();
        if (days == null || days.isEmpty()) {
            sb.append("- Chưa có dữ liệu\n");
            return;
        }
        Integer targetCalories = data.targets() != null ? data.targets().getCalories() : null;
        for (CoachContextData.DaySummary d : days) {
            sb.append("- ").append(d.date().format(DATE_FMT)).append(": ")
                    .append(formatCalories(d.totals())).append("/").append(orDash(targetCalories)).append(" kcal\n");
        }
    }

    private static void appendWeights(StringBuilder sb, CoachContextData data) {
        List<CoachContextData.WeightEntry> weights = data.recentWeights();
        if (weights == null || weights.isEmpty()) {
            sb.append("- Chưa có dữ liệu\n");
            return;
        }
        for (CoachContextData.WeightEntry w : weights) {
            sb.append("- ").append(w.date().format(DATE_FMT)).append(": ").append(w.weightKg()).append("kg\n");
        }
    }

    private static String formatCalories(MacroTotals totals) {
        return totals == null || totals.getCalories() == null ? "0" : String.valueOf(Math.round(totals.getCalories()));
    }

    private static String formatGram(Double g) {
        return g == null ? "0" : String.valueOf(Math.round(g));
    }

    private static String orDash(Object v) {
        return v == null ? "?" : v.toString();
    }

    private static String vi(Enum<?> e) {
        return e == null ? "chưa rõ" : e.name();
    }
}
