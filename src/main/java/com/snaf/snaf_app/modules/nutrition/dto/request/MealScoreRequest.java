package com.snaf.snaf_app.modules.nutrition.dto.request;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Body POST /meals/score — chấm lại điểm bữa ăn khi user sửa món ở màn kết quả phân tích ảnh,
 * KHÔNG tốn lượt AI (deterministic, xem MealScoreCalculator).
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealScoreRequest {

    @NotNull(message = "Loại bữa ăn không được để trống")
    private MealType mealType;

    @NotEmpty(message = "Phải có ít nhất 1 món ăn")
    @Size(max = 30, message = "Tối đa 30 món ăn")
    @Valid
    private List<MealItemRequest> items;

    /** Giá trị lạ bị bỏ qua (xem FoodFlag#parseOrNull) — optional. */
    private List<String> flags;

    /** Điểm QUALITY (0–15) do AI chấm — có thì dùng thay công thức rule theo flags. Optional. */
    @Min(value = 0, message = "aiQuality phải từ 0 đến 15")
    @Max(value = 15, message = "aiQuality phải từ 0 đến 15")
    private Integer aiQuality;
}
