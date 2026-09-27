package com.snaf.snaf_app.modules.nutrition.enums;

import com.snaf.snaf_app.shared.common.util.DateUtils;

import java.time.LocalTime;

/**
 * Thứ tự khai báo enum PHẢI đúng thứ tự hiển thị cố định theo contract (B2):
 * BREAKFAST, LUNCH, DINNER, SNACK — NutritionDayResponse.meals lặp qua
 * MealType.values() để luôn trả đủ 4 phần tử đúng thứ tự này.
 */
public enum MealType {
    BREAKFAST,
    LUNCH,
    DINNER,
    SNACK;

    /**
     * Suy mealType từ giờ VN hiện tại khi client không gửi (POST /meals/analyze,
     * GET /nutrition/suggestions — xem contract): 05:00–09:59 BREAKFAST, 10:00–13:59 LUNCH,
     * 14:00–16:59 SNACK, 17:00–21:59 DINNER, còn lại (22:00–04:59) SNACK.
     */
    public static MealType inferFromVnNow() {
        return inferFromTime(LocalTime.now(DateUtils.VN_ZONE));
    }

    public static MealType inferFromTime(LocalTime time) {
        if (!time.isBefore(LocalTime.of(5, 0)) && time.isBefore(LocalTime.of(10, 0))) {
            return BREAKFAST;
        }
        if (!time.isBefore(LocalTime.of(10, 0)) && time.isBefore(LocalTime.of(14, 0))) {
            return LUNCH;
        }
        if (!time.isBefore(LocalTime.of(14, 0)) && time.isBefore(LocalTime.of(17, 0))) {
            return SNACK;
        }
        if (!time.isBefore(LocalTime.of(17, 0)) && time.isBefore(LocalTime.of(22, 0))) {
            return DINNER;
        }
        return SNACK;
    }
}
