package com.snaf.snaf_app.shared.common.nutrition;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import com.snaf.snaf_app.shared.common.dto.MealScoreComponent;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.FoodFlag;
import com.snaf.snaf_app.shared.common.enums.Goal;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chấm điểm 1 bữa ăn (0–100) so với mục tiêu dinh dưỡng ngày — DETERMINISTIC ngoại trừ thành
 * phần QUALITY (có thể do AI chấm, xem tham số {@code aiQuality}), không phụ thuộc Spring (class
 * thuần, dễ unit test). Dùng cho POST /meals/analyze (field {@code score}) và POST /meals/score.
 *
 * <p><b>Ngân sách mỗi bữa</b> = % cố định của targets ngày theo loại bữa (xem {@link #mealBudgetShare}):
 * BREAKFAST 25%, LUNCH 35%, DINNER 30%, SNACK 10%. Mọi thành phần bên dưới so sánh bữa ăn với
 * ngân sách này, KHÔNG so với targets cả ngày.
 *
 * <p><b>1) CALORIES (tối đa 40 điểm)</b> — so calo bữa ăn với ngân sách bữa:
 * {@code diff = (mealCalories - budget) / budget}. Phạt tuyến tính theo |diff|, có hệ số phạt
 * bất đối xứng theo {@code goal}: LOSE phạt vượt calo nặng hơn (×1.5), nhẹ hơn khi thiếu (×0.7);
 * GAIN ngược lại (thiếu calo bị phạt ×1.5, vượt nhẹ hơn ×0.7); MAINTAIN phạt đều 2 chiều (×1.0).
 * {@code points = round(40 × max(0, 1 - penaltyFactor × |diff|))}.
 *
 * <p><b>2) MACRO_BALANCE (tối đa 30 điểm)</b> — so tỷ lệ NĂNG LƯỢNG (không phải gram) từ
 * đạm/béo/tinh bột của bữa ăn với tỷ lệ tương ứng của targets NGÀY (không nhân theo ngân sách
 * bữa vì tỷ lệ % không đổi theo khẩu phần). Tổng độ lệch tuyệt đối giữa 2 phân bố (mỗi phân bố
 * tổng = 1) nằm trong [0, 2] — chia 2 để chuẩn hoá về [0, 1] (biến thiên toàn phần):
 * {@code points = round(30 × (1 - totalVariation))}. Bữa ăn không có calo (toàn 0) → 0 điểm
 * (không đủ dữ liệu để đánh giá cân bằng).
 *
 * <p><b>3) PROTEIN (tối đa 15 điểm)</b> — so đạm bữa ăn với phần đạm ngân sách bữa
 * ({@code targets.proteinG × mealBudgetShare}): {@code points = round(15 × clamp(ratio, 0, 1))}
 * (đủ hoặc dư đạm không bị trừ điểm — thiếu đạm phổ biến hơn thừa và ít hại hơn).
 *
 * <p><b>4) QUALITY (tối đa 15 điểm)</b> — chấm LAI: nếu có {@code aiQuality} (AI chấm lúc phân
 * tích ảnh, 0–15) thì dùng thẳng giá trị này (kẹp [0,15]), nhãn "Chất lượng (AI)"; không có thì
 * dùng công thức rule cũ theo flags: điểm nền 8/15, +2 mỗi flag tích cực (tối đa 3 flag được
 * tính, +6), −3 mỗi flag tiêu cực (tối đa 4 flag được tính, −12), kẹp về [0, 15], nhãn
 * "Chất lượng". {@code qualitySource} trả "AI" hoặc "RULE" tương ứng.
 *
 * <p><b>Tổng điểm</b> = tổng 4 thành phần (0–100). <b>Xếp hạng</b>: A ≥ 85, B ≥ 70, C ≥ 55,
 * D ≥ 40, còn lại F. <b>highlights/improvements</b> sinh theo rule cố định (không phải AI),
 * tối đa 3 câu mỗi loại, ưu tiên theo thứ tự: cảnh báo sai loại bữa (nếu có) → CALORIES →
 * PROTEIN → MACRO_BALANCE → QUALITY.
 */
public final class MealScoreCalculator {

    private MealScoreCalculator() {
    }

    private static final Map<MealType, Double> MEAL_BUDGET_SHARE = new EnumMap<>(MealType.class);
    private static final Map<MealType, String> MEAL_TYPE_LABEL = new EnumMap<>(MealType.class);

    static {
        MEAL_BUDGET_SHARE.put(MealType.BREAKFAST, 0.25);
        MEAL_BUDGET_SHARE.put(MealType.LUNCH, 0.35);
        MEAL_BUDGET_SHARE.put(MealType.DINNER, 0.30);
        MEAL_BUDGET_SHARE.put(MealType.SNACK, 0.10);

        MEAL_TYPE_LABEL.put(MealType.BREAKFAST, "bữa sáng");
        MEAL_TYPE_LABEL.put(MealType.LUNCH, "bữa trưa");
        MEAL_TYPE_LABEL.put(MealType.DINNER, "bữa tối");
        MEAL_TYPE_LABEL.put(MealType.SNACK, "bữa phụ");
    }

    public static double mealBudgetShare(MealType mealType) {
        return MEAL_BUDGET_SHARE.getOrDefault(mealType, 0.25);
    }

    /** Overload cũ (KHÔNG có điểm AI) — giữ tương thích chỗ chưa cần AI, tương đương aiQuality=null. */
    public static MealScore calculate(MealType mealType, Goal goal, TargetsResponse targets,
                                       MacroTotals mealTotals, Set<FoodFlag> flags) {
        return calculate(mealType, goal, targets, mealTotals, flags, null);
    }

    /**
     * @param mealTotals tổng calo/macro thực tế của bữa ăn (món trong bữa, sau khi đã tính từ
     *                   items — quantity đã áp dụng, KHÔNG phải giá trị/1 đơn vị)
     * @param flags      nhãn bữa ăn (từ AI hoặc user sửa) — giá trị null-safe, coi rỗng nếu null
     * @param aiQuality  điểm QUALITY do AI chấm (0–15, xem GeminiFoodAnalysisService), null →
     *                   dùng công thức rule theo flags. Caller tự kẹp/tính trước (vd trung bình
     *                   có trọng số calo của nhiều món — xem MealServiceImpl#toMealResponse).
     * @return null nếu targets null (hồ sơ chưa hoàn thiện) — caller tự kiểm tra trước khi gọi
     */
    public static MealScore calculate(MealType mealType, Goal goal, TargetsResponse targets,
                                       MacroTotals mealTotals, Set<FoodFlag> flags, Integer aiQuality) {
        if (targets == null || mealType == null) {
            return null;
        }
        Goal effectiveGoal = goal != null ? goal : Goal.MAINTAIN;
        Set<FoodFlag> effectiveFlags = flags != null ? flags : Set.of();
        double share = mealBudgetShare(mealType);
        double budget = nz(targets.getCalories()) * share;
        double mealCalories = nz(mealTotals != null ? mealTotals.getCalories() : null);

        MealScoreComponent calories = scoreCalories(budget, mealCalories, effectiveGoal);
        MealScoreComponent macroBalance = scoreMacroBalance(mealTotals, targets);
        MealScoreComponent protein = scoreProtein(mealTotals, targets, share);
        MealScoreComponent quality = scoreQuality(effectiveFlags, aiQuality);
        String qualitySource = aiQuality != null ? "AI" : "RULE";

        int value = calories.getPoints() + macroBalance.getPoints() + protein.getPoints() + quality.getPoints();

        return MealScore.builder()
                .value(value)
                .grade(grade(value))
                .breakdown(List.of(calories, macroBalance, protein, quality))
                .highlights(buildHighlights(calories, macroBalance, protein, quality, effectiveFlags, aiQuality))
                .improvements(buildImprovements(mealType, budget, mealCalories, calories, macroBalance, protein,
                        quality, effectiveFlags, aiQuality))
                .mealBudgetCalories((int) Math.round(budget))
                .qualitySource(qualitySource)
                .build();
    }

    private static String grade(int value) {
        if (value >= 85) return "A";
        if (value >= 70) return "B";
        if (value >= 55) return "C";
        if (value >= 40) return "D";
        return "F";
    }

    private static MealScoreComponent scoreCalories(double budget, double mealCalories, Goal goal) {
        int points;
        if (budget <= 0) {
            points = 0;
        } else {
            double diff = (mealCalories - budget) / budget;
            double penaltyFactor = penaltyFactor(diff, goal);
            points = clampRound(40 * Math.max(0, 1 - penaltyFactor * Math.abs(diff)), 40);
        }
        return component("CALORIES", "Năng lượng", points, 40);
    }

    /** Vượt calo (diff > 0) hay thiếu calo (diff < 0) bị phạt khác nhau tùy goal. */
    private static double penaltyFactor(double diff, Goal goal) {
        boolean excess = diff > 0;
        return switch (goal) {
            case LOSE -> excess ? 1.5 : 0.7;
            case GAIN -> excess ? 0.7 : 1.5;
            case MAINTAIN -> 1.0;
        };
    }

    private static MealScoreComponent scoreMacroBalance(MacroTotals mealTotals, TargetsResponse targets) {
        double mealP = nz(mealTotals != null ? mealTotals.getProteinG() : null);
        double mealF = nz(mealTotals != null ? mealTotals.getFatG() : null);
        double mealC = nz(mealTotals != null ? mealTotals.getCarbsG() : null);
        double mealEnergy = mealP * 4 + mealF * 9 + mealC * 4;

        double tgtP = nz(targets.getProteinG());
        double tgtF = nz(targets.getFatG());
        double tgtC = nz(targets.getCarbsG());
        double tgtEnergy = tgtP * 4 + tgtF * 9 + tgtC * 4;

        int points;
        if (mealEnergy <= 0 || tgtEnergy <= 0) {
            points = 0;
        } else {
            double dP = Math.abs(mealP * 4 / mealEnergy - tgtP * 4 / tgtEnergy);
            double dF = Math.abs(mealF * 9 / mealEnergy - tgtF * 9 / tgtEnergy);
            double dC = Math.abs(mealC * 4 / mealEnergy - tgtC * 4 / tgtEnergy);
            double totalVariation = (dP + dF + dC) / 2.0; // trong [0, 1]
            points = clampRound(30 * (1 - totalVariation), 30);
        }
        return component("MACRO_BALANCE", "Cân bằng macro", points, 30);
    }

    private static MealScoreComponent scoreProtein(MacroTotals mealTotals, TargetsResponse targets, double share) {
        double mealProteinTarget = nz(targets.getProteinG()) * share;
        double mealProtein = nz(mealTotals != null ? mealTotals.getProteinG() : null);
        int points;
        if (mealProteinTarget <= 0) {
            points = mealProtein > 0 ? 15 : 0;
        } else {
            double ratio = mealProtein / mealProteinTarget;
            points = clampRound(15 * Math.min(1, Math.max(0, ratio)), 15);
        }
        return component("PROTEIN", "Đạm", points, 15);
    }

    private static MealScoreComponent scoreQuality(Set<FoodFlag> flags, Integer aiQuality) {
        if (aiQuality != null) {
            int points = clampInt(aiQuality, 0, 15);
            return component("QUALITY", "Chất lượng (AI)", points, 15);
        }
        int points = ruleQualityPoints(flags);
        return component("QUALITY", "Chất lượng", points, 15);
    }

    /**
     * Điểm QUALITY theo rule cố định (nền 8/15, +2 mỗi flag tích cực tối đa 3, −3 mỗi flag tiêu
     * cực tối đa 4, kẹp [0,15]) — dùng khi không có điểm AI. Public để MealServiceImpl tính điểm
     * quality cho TỪNG món (không có ai_quality) khi trung bình có trọng số calo bữa đã lưu.
     */
    public static int ruleQualityPoints(Set<FoodFlag> flags) {
        Set<FoodFlag> effective = flags != null ? flags : Set.of();
        long positive = effective.stream().filter(FoodFlag::isPositive).limit(3).count();
        long negative = effective.stream().filter(f -> !f.isPositive()).limit(4).count();
        return clampRound(8 + positive * 2 - negative * 3, 15);
    }

    private static MealScoreComponent component(String key, String label, int points, int max) {
        return MealScoreComponent.builder().key(key).label(label).points(points).max(max).build();
    }

    private static List<String> buildHighlights(MealScoreComponent calories, MealScoreComponent macro,
                                                  MealScoreComponent protein, MealScoreComponent quality,
                                                  Set<FoodFlag> flags, Integer aiQuality) {
        List<String> out = new ArrayList<>();
        if (calories.getPoints() >= calories.getMax() * 0.85) {
            out.add("Năng lượng bữa ăn cân đối với mục tiêu");
        }
        if (protein.getPoints() >= protein.getMax() * 0.8) {
            out.add("Đủ đạm cho bữa ăn này");
        }
        if (macro.getPoints() >= macro.getMax() * 0.8) {
            out.add("Tỷ lệ đạm/béo/tinh bột khá cân đối");
        }
        if (aiQuality != null) {
            if (aiQuality >= 12 && out.size() < 3) {
                out.add("Món ăn chất lượng tốt");
            }
        } else {
            for (FoodFlag f : flags) {
                if (f.isPositive()) {
                    out.add(positiveFlagSentence(f));
                }
                if (out.size() >= 3) {
                    break;
                }
            }
        }
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    private static List<String> buildImprovements(MealType mealType, double budget, double mealCalories,
                                                    MealScoreComponent calories, MealScoreComponent macro,
                                                    MealScoreComponent protein, MealScoreComponent quality,
                                                    Set<FoodFlag> flags, Integer aiQuality) {
        List<String> out = new ArrayList<>();

        // Gợi ý sai loại bữa: SNACK mà calo bữa lớn hơn hẳn 1 bữa phụ bình thường -> luôn đứng đầu.
        if (mealType == MealType.SNACK && mealCalories >= Math.max(400, 2.5 * budget)) {
            out.add("Bữa này giống bữa chính hơn bữa phụ — đổi loại bữa để chấm chính xác hơn");
        }

        if (calories.getPoints() < 28 && out.size() < 3) {
            double diff = mealCalories - budget;
            long roundedBudget = roundTo10(budget);
            if (diff > 0) {
                long roundedDiff = roundTo10(diff);
                out.add("Vượt ~" + roundedDiff + " kcal so với mức gợi ý cho " + mealTypeLabel(mealType)
                        + " (~" + roundedBudget + " kcal)");
            } else if (diff < 0) {
                long roundedDiff = roundTo10(-diff);
                out.add("Thiếu ~" + roundedDiff + " kcal so với mức gợi ý cho " + mealTypeLabel(mealType)
                        + " (~" + roundedBudget + " kcal)");
            }
        }

        if (protein.getPoints() < protein.getMax() * 0.5 && out.size() < 3) {
            out.add("Nên thêm nguồn đạm nạc (ức gà, cá, trứng, đậu hũ)");
        }
        if (macro.getPoints() < macro.getMax() * 0.5 && out.size() < 3) {
            out.add("Cân bằng lại tỷ lệ đạm/béo/tinh bột cho hợp lý hơn");
        }

        if (aiQuality != null) {
            if (aiQuality <= 6 && out.size() < 3) {
                out.add("Chất lượng món chưa tốt — thêm rau, bớt chiên rán/đồ ngọt");
            }
        } else {
            for (FoodFlag f : flags) {
                if (!f.isPositive()) {
                    out.add(negativeFlagSentence(f));
                }
                if (out.size() >= 3) {
                    break;
                }
            }
        }
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    private static String mealTypeLabel(MealType mealType) {
        return MEAL_TYPE_LABEL.getOrDefault(mealType, "bữa ăn");
    }

    private static long roundTo10(double value) {
        return Math.round(value / 10.0) * 10;
    }

    private static String positiveFlagSentence(FoodFlag flag) {
        return switch (flag) {
            case VEGETABLES -> "Có rau củ, tốt cho chất xơ";
            case LEAN_PROTEIN -> "Có đạm nạc, ít chất béo xấu";
            case WHOLE_GRAIN -> "Dùng ngũ cốc nguyên hạt, tốt cho tiêu hóa";
            case FRUIT -> "Có trái cây, bổ sung vitamin";
            default -> "Lựa chọn tốt cho bữa ăn";
        };
    }

    private static String negativeFlagSentence(FoodFlag flag) {
        return switch (flag) {
            case FRIED -> "Món chiên nhiều dầu mỡ — hạn chế lần sau, ưu tiên luộc/hấp";
            case HIGH_SUGAR -> "Khá nhiều đường — cân nhắc giảm bớt đồ ngọt";
            case SUGARY_DRINK -> "Đồ uống nhiều đường — thử thay bằng nước lọc/trà không đường";
            case PROCESSED_MEAT -> "Có thịt chế biến sẵn — không nên ăn thường xuyên";
            case HIGH_SODIUM -> "Món khá mặn — giảm nước chấm/gia vị lần sau";
            default -> "Cân nhắc lựa chọn lành mạnh hơn";
        };
    }

    private static int clampRound(double value, int max) {
        long rounded = Math.round(value);
        if (rounded < 0) {
            return 0;
        }
        return (int) Math.min(rounded, max);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double nz(Double v) {
        return v != null ? v : 0.0;
    }

    private static double nz(Integer v) {
        return v != null ? v : 0.0;
    }
}
