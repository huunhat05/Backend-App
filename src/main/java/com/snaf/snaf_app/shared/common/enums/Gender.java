package com.snaf.snaf_app.shared.common.enums;

import lombok.Getter;

/**
 * Giới tính — dùng cho request/response B1 (hồ sơ sức khỏe). accounts.gender ở DB vẫn là
 * VARCHAR (xem Account entity, không đổi để không đụng module auth) — enum này chỉ dùng ở
 * tầng DTO/tính toán, convert qua lại bằng {@link Enum#name()}/{@link Enum#valueOf}.
 * bmrOffset = hằng số `s` trong công thức Mifflin-St Jeor (xem NutritionTargetCalculator).
 */
@Getter
public enum Gender {
    MALE(5),
    FEMALE(-161),
    OTHER(-78);

    private final int bmrOffset;

    Gender(int bmrOffset) {
        this.bmrOffset = bmrOffset;
    }
}
