package com.snaf.snaf_app.modules.home.services.impl;

import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse;
import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse.Achievement;
import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse.Insight;
import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse.Mission;
import com.snaf.snaf_app.modules.home.services.HomeService;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.repository.MealRepository;
import com.snaf.snaf_app.modules.nutrition.repository.MealRepository.MealAggregate;
import com.snaf.snaf_app.modules.profile.entity.WeightLog;
import com.snaf.snaf_app.modules.profile.repository.WeightLogRepository;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Trang chủ — mọi số liệu (điểm, chuỗi ngày, nhiệm vụ, huy hiệu, nhận xét) đều SUY RA từ
 * nhật ký bữa ăn + cân nặng: 1 query gộp theo (ngày, loại bữa) + 1 query weight logs.
 * Không lưu trạng thái riêng → không lệch dữ liệu, sửa/xóa món là điểm tự cập nhật theo.
 *
 * Lưu ý: nhiệm vụ "đạt mục tiêu" của các ngày cũ được chấm theo mục tiêu HIỆN TẠI của hồ sơ
 * (không lưu lịch sử mục tiêu) — đổi hồ sơ có thể làm tổng điểm thay đổi nhẹ.
 */
@Service
@RequiredArgsConstructor
public class HomeServiceImpl implements HomeService {

    private static final Set<MealType> MAIN_MEALS = EnumSet.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);

    /** "Đạt mục tiêu calo" = trong khoảng 85%–110% — cùng ngưỡng với lịch tháng ở client. */
    private static final double CAL_MIN_RATIO = 0.85;
    private static final double CAL_MAX_RATIO = 1.10;
    private static final double PROTEIN_MIN_RATIO = 0.90;

    private static final int PTS_FIRST_MEAL = 10;
    private static final int PTS_THREE_MEALS = 30;
    private static final int PTS_CALORIES = 30;
    private static final int PTS_PROTEIN = 20;
    private static final int PTS_WEIGHT = 10;

    private final MealRepository mealRepository;
    private final WeightLogRepository weightLogRepository;
    private final ProfileService profileService;

    /** Tổng 1 ngày, gộp từ các bữa có món. */
    private static final class Day {
        double calories;
        double proteinG;
        double fatG;
        double carbsG;
        final Set<MealType> mealTypes = EnumSet.noneOf(MealType.class);

        int mainMeals() {
            int n = 0;
            for (MealType t : mealTypes) {
                if (MAIN_MEALS.contains(t)) {
                    n++;
                }
            }
            return n;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public HomeSummaryResponse getSummary(UUID accountId, String rawDate) {
        LocalDate today = StringUtils.hasText(rawDate) ? DateUtils.parseAndValidate(rawDate) : DateUtils.today();
        TargetsResponse targets = profileService.getCurrentTargets(accountId);

        // Chỉ tính tới "hôm nay" của client — bữa ghi trước cho ngày mai không được cộng điểm sớm.
        TreeMap<LocalDate, Day> days = new TreeMap<>();
        for (MealAggregate row : mealRepository.aggregateByDateAndType(accountId)) {
            if (row.getMealDate().isAfter(today)) {
                continue;
            }
            Day day = days.computeIfAbsent(row.getMealDate(), d -> new Day());
            day.calories += nz(row.getCalories());
            day.proteinG += nz(row.getProteinG());
            day.fatG += nz(row.getFatG());
            day.carbsG += nz(row.getCarbsG());
            day.mealTypes.add(row.getMealType());
        }

        Set<LocalDate> weightDates = new HashSet<>();
        for (WeightLog log : weightLogRepository.findByAccountId(accountId)) {
            if (!log.getLogDate().isAfter(today)) {
                weightDates.add(log.getLogDate());
            }
        }

        Day todayData = days.getOrDefault(today, new Day());
        boolean weightToday = weightDates.contains(today);

        // ── Điểm: cộng điểm nhiệm vụ đã xong của MỌI ngày ─────────────────────────
        Set<LocalDate> scoredDates = new HashSet<>(days.keySet());
        scoredDates.addAll(weightDates);
        int totalPoints = 0;
        int targetDays = 0;
        int totalMeals = 0;
        for (LocalDate date : scoredDates) {
            Day day = days.get(date);
            totalPoints += pointsOf(day, weightDates.contains(date), targets);
            if (day != null) {
                totalMeals += day.mealTypes.size();
                if (caloriesOnTarget(day, targets)) {
                    targetDays++;
                }
            }
        }

        List<Mission> missions = buildMissions(todayData, weightToday, targets);
        int todayPoints = 0;
        int todayMax = 0;
        for (Mission m : missions) {
            todayMax += m.getPoints();
            if (m.isCompleted()) {
                todayPoints += m.getPoints();
            }
        }

        int currentStreak = currentStreak(days, today);
        int bestStreak = Math.max(bestStreak(days), currentStreak);

        return HomeSummaryResponse.builder()
                .date(today)
                .today(HomeSummaryResponse.Today.builder()
                        .totals(MacroTotals.builder()
                                .calories(round1(todayData.calories))
                                .proteinG(round1(todayData.proteinG))
                                .fatG(round1(todayData.fatG))
                                .carbsG(round1(todayData.carbsG))
                                .build())
                        .targets(targets)
                        .loggedMealTypes(new ArrayList<>(todayData.mealTypes))
                        .weightLogged(weightToday)
                        .build())
                .streak(HomeSummaryResponse.Streak.builder()
                        .current(currentStreak)
                        .best(bestStreak)
                        .loggedToday(days.containsKey(today))
                        .build())
                .points(HomeSummaryResponse.Points.builder()
                        .total(totalPoints)
                        .today(todayPoints)
                        .todayMax(todayMax)
                        .build())
                .missions(missions)
                .achievements(buildAchievements(days.size(), bestStreak, totalMeals, targetDays,
                        weightDates.size(), totalPoints))
                .insight(buildInsight(days, today, targets, currentStreak))
                .build();
    }

    // ── Nhiệm vụ hằng ngày ────────────────────────────────────────────────────────

    private List<Mission> buildMissions(Day day, boolean weightLogged, TargetsResponse targets) {
        List<Mission> missions = new ArrayList<>();
        int mealCount = day.mealTypes.size();
        missions.add(mission("FIRST_MEAL", "Ghi bữa đầu tiên", "Ghi ít nhất một bữa ăn trong hôm nay.",
                PTS_FIRST_MEAL, Math.min(mealCount, 1), 1, "bữa", mealCount >= 1));
        missions.add(mission("THREE_MEALS", "Ghi đủ 3 bữa chính", "Ghi đủ bữa sáng, trưa và tối.",
                PTS_THREE_MEALS, day.mainMeals(), 3, "bữa", day.mainMeals() >= 3));
        // Chưa có mục tiêu (hồ sơ chưa hoàn thiện) → bỏ 2 nhiệm vụ so với mục tiêu.
        if (targets != null && targets.getCalories() != null && targets.getCalories() > 0) {
            missions.add(mission("CALORIES", "Đạt mục tiêu calo",
                    "Tổng calo trong khoảng 85%–110% mục tiêu.",
                    PTS_CALORIES, Math.round(day.calories), targets.getCalories(), "kcal",
                    caloriesOnTarget(day, targets)));
        }
        if (targets != null && targets.getProteinG() != null && targets.getProteinG() > 0) {
            missions.add(mission("PROTEIN", "Đủ protein", "Ăn đủ ít nhất 90% lượng protein mục tiêu.",
                    PTS_PROTEIN, Math.round(day.proteinG), targets.getProteinG(), "g",
                    proteinOnTarget(day, targets)));
        }
        missions.add(mission("WEIGHT", "Cập nhật cân nặng", "Ghi cân nặng của bạn hôm nay.",
                PTS_WEIGHT, weightLogged ? 1 : 0, 1, "lần", weightLogged));
        return missions;
    }

    private static Mission mission(String code, String title, String description, int points,
                                   double progress, double target, String unit, boolean completed) {
        return Mission.builder()
                .code(code)
                .title(title)
                .description(description)
                .points(points)
                .progress(progress)
                .target(target)
                .unit(unit)
                .completed(completed)
                .build();
    }

    /** Điểm 1 ngày — PHẢI khớp với điều kiện completed trong {@link #buildMissions}. */
    private static int pointsOf(Day day, boolean weightLogged, TargetsResponse targets) {
        int points = weightLogged ? PTS_WEIGHT : 0;
        if (day == null || day.mealTypes.isEmpty()) {
            return points;
        }
        points += PTS_FIRST_MEAL;
        if (day.mainMeals() >= 3) {
            points += PTS_THREE_MEALS;
        }
        if (caloriesOnTarget(day, targets)) {
            points += PTS_CALORIES;
        }
        if (proteinOnTarget(day, targets)) {
            points += PTS_PROTEIN;
        }
        return points;
    }

    private static boolean caloriesOnTarget(Day day, TargetsResponse targets) {
        if (day == null || targets == null || targets.getCalories() == null || targets.getCalories() <= 0) {
            return false;
        }
        double ratio = day.calories / targets.getCalories();
        return ratio >= CAL_MIN_RATIO && ratio <= CAL_MAX_RATIO;
    }

    private static boolean proteinOnTarget(Day day, TargetsResponse targets) {
        if (day == null || targets == null || targets.getProteinG() == null || targets.getProteinG() <= 0) {
            return false;
        }
        return day.proteinG / targets.getProteinG() >= PROTEIN_MIN_RATIO;
    }

    // ── Chuỗi ngày ────────────────────────────────────────────────────────────────

    /** Hôm nay chưa ghi thì chuỗi vẫn giữ (tính tới hôm qua) — chỉ đứt khi bỏ trọn 1 ngày. */
    private static int currentStreak(TreeMap<LocalDate, Day> days, LocalDate today) {
        LocalDate cursor = days.containsKey(today) ? today : today.minusDays(1);
        int streak = 0;
        while (days.containsKey(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    private static int bestStreak(TreeMap<LocalDate, Day> days) {
        int best = 0;
        int run = 0;
        LocalDate prev = null;
        for (LocalDate date : days.keySet()) {
            run = (prev != null && prev.plusDays(1).equals(date)) ? run + 1 : 1;
            best = Math.max(best, run);
            prev = date;
        }
        return best;
    }

    // ── Huy hiệu ──────────────────────────────────────────────────────────────────

    private static List<Achievement> buildAchievements(int loggedDays, int bestStreak, int totalMeals,
                                                       int targetDays, int weightLogs, int totalPoints) {
        List<Achievement> list = new ArrayList<>();
        list.add(achievement("FIRST_LOG", "Khởi đầu", "Ghi bữa ăn đầu tiên.", loggedDays, 1));
        list.add(achievement("STREAK_3", "Giữ nhịp", "Ghi liên tục 3 ngày.", bestStreak, 3));
        list.add(achievement("STREAK_7", "Một tuần bền bỉ", "Ghi liên tục 7 ngày.", bestStreak, 7));
        list.add(achievement("STREAK_30", "Kỷ luật thép", "Ghi liên tục 30 ngày.", bestStreak, 30));
        list.add(achievement("MEALS_30", "30 bữa ăn", "Ghi tổng cộng 30 bữa.", totalMeals, 30));
        list.add(achievement("MEALS_100", "100 bữa ăn", "Ghi tổng cộng 100 bữa.", totalMeals, 100));
        list.add(achievement("TARGET_7", "Đúng mục tiêu", "7 ngày đạt mục tiêu calo.", targetDays, 7));
        list.add(achievement("WEIGHT_5", "Theo dõi cân nặng", "Ghi cân nặng 5 lần.", weightLogs, 5));
        list.add(achievement("POINTS_1000", "Nghìn điểm", "Tích lũy 1.000 điểm.", totalPoints, 1000));
        return list;
    }

    private static Achievement achievement(String code, String title, String description, int progress, int target) {
        return Achievement.builder()
                .code(code)
                .title(title)
                .description(description)
                .progress(Math.min(progress, target))
                .target(target)
                .unlocked(progress >= target)
                .build();
    }

    // ── Nhận xét (theo quy tắc, KHÔNG gọi AI → không tốn lượt Coach) ───────────────

    /** Xét 7 ngày trước hôm nay (hôm nay chưa trọn ngày nên không đưa vào nhận xét xu hướng). */
    private static Insight buildInsight(Map<LocalDate, Day> days, LocalDate today, TargetsResponse targets,
                                        int streak) {
        List<Day> recent = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            Day day = days.get(today.minusDays(i));
            if (day != null) {
                recent.add(day);
            }
        }
        int n = recent.size();

        if (n == 0 && !days.containsKey(today)) {
            return insight("INFO",
                    "Ghi bữa ăn đầu tiên hôm nay để mình hiểu thói quen ăn uống của bạn nhé.",
                    "Mình nên bắt đầu theo dõi ăn uống như thế nào?");
        }
        if (targets == null) {
            return insight("INFO",
                    "Hoàn thiện hồ sơ sức khỏe để mình tính mục tiêu calo và nhận xét sát hơn cho bạn.",
                    "Mục tiêu calo hằng ngày được tính như thế nào?");
        }
        if (n >= 2) {
            // Cần ít nhất nửa số ngày (tối thiểu 2) cùng một vấn đề mới gọi là xu hướng.
            int threshold = Math.max(2, (n + 1) / 2);
            int lowProtein = 0;
            int overCal = 0;
            int underCal = 0;
            int noBreakfast = 0;
            for (Day day : recent) {
                if (targets.getProteinG() != null && targets.getProteinG() > 0
                        && day.proteinG / targets.getProteinG() < 0.8) {
                    lowProtein++;
                }
                if (targets.getCalories() != null && targets.getCalories() > 0) {
                    double ratio = day.calories / targets.getCalories();
                    if (ratio > CAL_MAX_RATIO) {
                        overCal++;
                    } else if (ratio < CAL_MIN_RATIO) {
                        underCal++;
                    }
                }
                if (!day.mealTypes.contains(MealType.BREAKFAST)) {
                    noBreakfast++;
                }
            }
            if (overCal >= threshold) {
                return insight("WARNING",
                        overCal + "/" + n + " ngày gần đây bạn ăn vượt mục tiêu calo. "
                                + "Thử giảm đồ ngọt, đồ chiên hoặc chia nhỏ khẩu phần bữa tối.",
                        "Gần đây mình hay ăn vượt calo, làm sao để kiểm soát tốt hơn?");
            }
            if (lowProtein >= threshold) {
                return insight("WARNING",
                        lowProtein + "/" + n + " ngày gần đây bạn ăn thiếu protein. "
                                + "Thử thêm trứng, ức gà, cá hoặc đậu phụ vào bữa ăn.",
                        "Mình hay thiếu protein, nên bổ sung món gì?");
            }
            if (underCal >= threshold) {
                return insight("WARNING",
                        underCal + "/" + n + " ngày gần đây bạn ăn ít hơn mục tiêu calo. "
                                + "Ăn quá ít dễ mệt và khó duy trì, hãy thêm một bữa phụ lành mạnh.",
                        "Mình thường ăn thiếu calo, nên thêm bữa phụ gì?");
            }
            if (noBreakfast >= threshold) {
                return insight("INFO",
                        noBreakfast + "/" + n + " ngày gần đây bạn chưa ghi bữa sáng. "
                                + "Một bữa sáng đủ đạm giúp no lâu và đỡ ăn vặt hơn.",
                        "Gợi ý cho mình vài bữa sáng nhanh mà đủ chất.");
            }
        }
        if (streak >= 3) {
            return insight("POSITIVE",
                    "Bạn đã ghi liên tục " + streak + " ngày. Giữ vững nhịp này nhé!",
                    "Nhận xét giúp mình chế độ ăn tuần này.");
        }
        return insight("POSITIVE",
                "Những ngày gần đây bạn ăn khá cân đối. Tiếp tục duy trì nhé!",
                "Nhận xét giúp mình chế độ ăn tuần này.");
    }

    private static Insight insight(String tone, String message, String coachPrompt) {
        return Insight.builder().tone(tone).message(message).coachPrompt(coachPrompt).build();
    }

    private static double nz(Double v) {
        return v != null ? v : 0.0;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
