package com.snaf.snaf_app.modules.coach.services;

import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;

import java.time.LocalDate;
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
        // Ghi rõ ngày + thứ để model tự quy đổi "hôm qua", "thứ 6", "ngày 19"...
        sb.append("\nHÔM NAY (").append(label(data.today())).append("):\n");
        appendToday(sb, data);
        sb.append("\n7 NGÀY GẦN NHẤT (calo ăn/mục tiêu, đạm, các món):\n");
        appendLast7Days(sb, data);
        appendRequestedDays(sb, data);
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
            sb.append("- ").append(label(d.date())).append(": ");
            if (d.itemNames() == null || d.itemNames().isEmpty()) {
                sb.append("không ghi bữa nào\n");
                continue;
            }
            sb.append(formatCalories(d.totals())).append("/").append(orDash(targetCalories)).append(" kcal, đạm ")
                    .append(formatGram(d.totals() != null ? d.totals().getProteinG() : null)).append("g — ")
                    .append(joinNames(d.itemNames())).append("\n");
        }
    }

    /** Chi tiết từng bữa của các ngày người dùng hỏi đích danh (có thể cũ hơn 7 ngày). */
    private static void appendRequestedDays(StringBuilder sb, CoachContextData data) {
        List<CoachContextData.RequestedDay> days = data.requestedDays();
        if (days == null || days.isEmpty()) {
            return;
        }
        sb.append("\nNGÀY NGƯỜI DÙNG ĐANG HỎI (dữ liệu đầy đủ của ngày đó, dùng để trả lời):\n");
        for (CoachContextData.RequestedDay d : days) {
            sb.append("- ").append(label(d.date())).append("/").append(d.date().getYear()).append(": ");
            if (d.locked()) {
                sb.append("ngoài phạm vi lịch sử của gói Free — hãy nói người dùng cần nâng cấp Pro "
                        + "để xem lại ngày này, KHÔNG nói là không có dữ liệu\n");
                continue;
            }
            if (d.meals() == null || d.meals().isEmpty()) {
                sb.append("người dùng không ghi bữa nào trong ngày này\n");
                continue;
            }
            sb.append("tổng ").append(formatCalories(d.totals())).append(" kcal, đạm ")
                    .append(formatGram(d.totals().getProteinG())).append("g, béo ")
                    .append(formatGram(d.totals().getFatG())).append("g, carbs ")
                    .append(formatGram(d.totals().getCarbsG())).append("g\n");
            for (CoachContextData.TodayMeal m : d.meals()) {
                sb.append("  + ").append(m.mealType()).append(": ").append(joinNames(m.itemNames()))
                        .append(" (").append(formatCalories(m.totals())).append(" kcal)\n");
            }
        }
    }

    private static final String[] WEEKDAYS = {"Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ nhật"};

    /** "Thứ 2 12/10" */
    private static String label(LocalDate date) {
        if (date == null) {
            return "?";
        }
        return WEEKDAYS[date.getDayOfWeek().getValue() - 1] + " " + date.format(DATE_FMT);
    }

    /** Tối đa 8 món/dòng để prompt không phình khi một ngày ghi rất nhiều món. */
    private static String joinNames(List<String> names) {
        if (names == null || names.isEmpty()) {
            return "(không rõ món)";
        }
        if (names.size() <= 8) {
            return String.join(", ", names);
        }
        return String.join(", ", names.subList(0, 8)) + " và " + (names.size() - 8) + " món khác";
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
