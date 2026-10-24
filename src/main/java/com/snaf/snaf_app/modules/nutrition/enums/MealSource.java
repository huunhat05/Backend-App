package com.snaf.snaf_app.modules.nutrition.enums;

/**
 * MANUAL = nhập tay; AI = từ phân tích ảnh; QUICK_ADD = ghi lại món hay ăn bằng 1 chạm
 * (GET /meals/frequent) — chấm điểm/điểm thưởng/nhiệm vụ xử lý như MANUAL.
 */
public enum MealSource {
    MANUAL,
    AI,
    QUICK_ADD
}
