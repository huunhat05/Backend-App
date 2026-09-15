package com.snaf.snaf_app.modules.nutrition.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 1 món ăn — dùng cho POST /meals (items[]) và PUT /meals/{mealId}/items/{itemId} (xem contract).
 * quantity/unit optional (null hợp lệ); calories/proteinG/fatG/carbsG bắt buộc.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealItemRequest {

    @NotBlank(message = "Tên món không được để trống")
    @Size(max = 150, message = "Tên món tối đa 150 ký tự")
    private String name;

    @DecimalMin(value = "0.0", inclusive = false, message = "Số lượng phải lớn hơn 0")
    @DecimalMax(value = "10000", message = "Số lượng tối đa 10000")
    private Double quantity;

    @Size(max = 20, message = "Đơn vị tối đa 20 ký tự")
    private String unit;

    @NotNull(message = "Calories không được để trống")
    @DecimalMin(value = "0.0", message = "Calories phải từ 0 đến 5000")
    @DecimalMax(value = "5000", message = "Calories phải từ 0 đến 5000")
    private Double calories;

    @NotNull(message = "Protein không được để trống")
    @DecimalMin(value = "0.0", message = "Protein phải từ 0 đến 1000")
    @DecimalMax(value = "1000", message = "Protein phải từ 0 đến 1000")
    private Double proteinG;

    @NotNull(message = "Fat không được để trống")
    @DecimalMin(value = "0.0", message = "Fat phải từ 0 đến 1000")
    @DecimalMax(value = "1000", message = "Fat phải từ 0 đến 1000")
    private Double fatG;

    @NotNull(message = "Carbs không được để trống")
    @DecimalMin(value = "0.0", message = "Carbs phải từ 0 đến 1000")
    @DecimalMax(value = "1000", message = "Carbs phải từ 0 đến 1000")
    private Double carbsG;
}
