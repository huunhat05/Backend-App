package com.snaf.snaf_app.modules.nutrition.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** Món hay ăn — khẩu phần/macro lấy từ lần ghi gần nhất, dùng để ghi lại bằng 1 chạm. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FrequentFoodResponse {

    private String name;
    private Double quantity;
    private String unit;
    private Double calories;
    private Double proteinG;
    private Double carbsG;
    private Double fatG;
    /** Số lần đã ghi trong cửa sổ thời gian (luôn >= 2). */
    private int count;
    private LocalDate lastUsedAt;
}
