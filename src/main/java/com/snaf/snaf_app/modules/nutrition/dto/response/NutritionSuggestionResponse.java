package com.snaf.snaf_app.modules.nutrition.dto.response;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/** GET /nutrition/suggestions — xem contract mục 2. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NutritionSuggestionResponse {

    private LocalDate date;
    private MealType mealType;

    /** targets − totals cả ngày, kẹp ≥ 0 (xem contract). */
    private TargetsResponse remaining;

    private String summary;

    /** 0–3 phần tử; shape tương thích MealItemRequest để "Thêm vào nhật ký" trực tiếp. */
    private List<Item> suggestions;

    /** Các bữa đã có món trong ngày — client đánh dấu chip bữa đã ghi. */
    private List<MealType> loggedMealTypes;

    /** Lượt gợi ý AI còn lại hôm nay (KHÔNG trừ khi cache hit). */
    private int remainingToday;

    private boolean cached;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Item {
        private String name;
        private Double quantity;
        private String unit;
        private Double calories;
        private Double proteinG;
        private Double fatG;
        private Double carbsG;
        private String reason;
    }
}
