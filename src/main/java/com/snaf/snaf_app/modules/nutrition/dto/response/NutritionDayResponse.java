package com.snaf.snaf_app.modules.nutrition.dto.response;

import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/** GET /nutrition?date= response — meals LUÔN đủ 4 phần tử theo thứ tự cố định (xem contract). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NutritionDayResponse {

    private LocalDate date;
    private MacroTotals totals;
    private TargetsResponse targets;
    private Double weightKg;
    private List<MealResponse> meals;
}
