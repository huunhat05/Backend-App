package com.snaf.snaf_app.shared.common.enums;

/**
 * Tập nhãn cố định mô tả đặc điểm dinh dưỡng của 1 bữa ăn — AI (phân tích ảnh) chỉ được chọn
 * trong tập này (giá trị lạ bị bỏ, xem GeminiFoodAnalysisService#parse), user cũng có thể gửi
 * lại khi sửa món (POST /meals/score). Dùng làm 1 phần của thành phần điểm QUALITY
 * (xem MealScoreCalculator).
 */
public enum FoodFlag {
    // Tích cực
    VEGETABLES,
    LEAN_PROTEIN,
    WHOLE_GRAIN,
    FRUIT,
    // Tiêu cực
    FRIED,
    HIGH_SUGAR,
    SUGARY_DRINK,
    PROCESSED_MEAT,
    HIGH_SODIUM;

    private static final java.util.Set<FoodFlag> POSITIVE = java.util.EnumSet.of(VEGETABLES, LEAN_PROTEIN, WHOLE_GRAIN, FRUIT);

    public boolean isPositive() {
        return POSITIVE.contains(this);
    }

    /** Parse danh sách (bỏ giá trị lạ/trùng), giữ thứ tự khai báo enum. null → rỗng. */
    public static java.util.Set<FoodFlag> parseAll(java.util.Collection<String> raws) {
        java.util.Set<FoodFlag> flags = java.util.EnumSet.noneOf(FoodFlag.class);
        if (raws != null) {
            for (String raw : raws) {
                FoodFlag f = parseOrNull(raw);
                if (f != null) {
                    flags.add(f);
                }
            }
        }
        return flags;
    }

    /** Dạng lưu DB (meal_items.flags): CSV tên enum; rỗng → null. */
    public static String toCsv(java.util.Set<FoodFlag> flags) {
        if (flags == null || flags.isEmpty()) {
            return null;
        }
        return String.join(",", flags.stream().map(Enum::name).toList());
    }

    public static java.util.Set<FoodFlag> fromCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return java.util.EnumSet.noneOf(FoodFlag.class);
        }
        return parseAll(java.util.Arrays.asList(csv.split(",")));
    }

    /** Parse an toàn — giá trị lạ/không nhận diện được trả về null thay vì ném exception. */
    public static FoodFlag parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return FoodFlag.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
