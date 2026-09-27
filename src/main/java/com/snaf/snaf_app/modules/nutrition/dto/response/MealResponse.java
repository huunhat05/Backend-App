package com.snaf.snaf_app.modules.nutrition.dto.response;

import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Slot trống (chưa có meal): id null, eatenTime null, items [], totals toàn 0 (xem contract). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealResponse {

    private UUID id;
    private MealType mealType;
    private LocalDate date;
    private LocalTime eatenTime;
    private String note;
    private String imageUrl;
    private MealSource source;
    private MacroTotals totals;
    private List<MealItemResponse> items;

    /**
     * Điểm bữa ăn tính lúc đọc (MealScoreCalculator, theo targets HIỆN TẠI) từ totals + union
     * flags các món. null nếu slot trống hoặc user chưa có targets.
     */
    private MealScore score;
}
