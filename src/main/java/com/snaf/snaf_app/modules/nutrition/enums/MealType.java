package com.snaf.snaf_app.modules.nutrition.enums;

/**
 * Thứ tự khai báo enum PHẢI đúng thứ tự hiển thị cố định theo contract (B2):
 * BREAKFAST, LUNCH, DINNER, SNACK — NutritionDayResponse.meals lặp qua
 * MealType.values() để luôn trả đủ 4 phần tử đúng thứ tự này.
 */
public enum MealType {
    BREAKFAST,
    LUNCH,
    DINNER,
    SNACK
}
