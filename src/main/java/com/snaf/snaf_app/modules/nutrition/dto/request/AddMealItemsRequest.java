package com.snaf.snaf_app.modules.nutrition.dto.request;

import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Body POST /meals — tạo meal nếu chưa có (theo account+date+mealType) rồi append món.
 * Phạm vi `date` (2020-01-01..hôm nay+1) validate thủ công trong service (→ 400 invalid_date),
 * KHÔNG dùng Bean Validation cho phần này (phụ thuộc "hôm nay", không map ra đúng mã lỗi contract).
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AddMealItemsRequest {

    @NotNull(message = "Ngày không được để trống")
    private LocalDate date;

    @NotNull(message = "Loại bữa ăn không được để trống")
    private MealType mealType;

    private LocalTime eatenTime;

    @Size(max = 255, message = "Ghi chú tối đa 255 ký tự")
    private String note;

    @NotEmpty(message = "Phải có ít nhất 1 món ăn")
    @Size(max = 20, message = "Tối đa 20 món ăn")
    @Valid
    private List<MealItemRequest> items;

    /** Nguồn tạo bữa ăn — null → mặc định MANUAL (xem MealServiceImpl). */
    private MealSource source;

    /**
     * Key ảnh tạm trả về từ POST /meals/analyze (field imageKey) — PHẢI có dạng
     * tmp/{accountId}/... (kiểm tra ở service), sẽ được "chốt" (promote) vào meal.
     */
    @Size(max = 255, message = "imageKey không hợp lệ")
    private String imageKey;

    /**
     * Nhãn dinh dưỡng từ POST /meals/analyze (field flags) — gán cho mọi món trong request này,
     * dùng chấm điểm bữa đã lưu. Optional, giá trị lạ bị bỏ (FoodFlag#parseOrNull).
     */
    @Size(max = 20, message = "Tối đa 20 nhãn")
    private List<String> flags;

    /**
     * Điểm QUALITY (0–15) từ POST /meals/analyze (field quality) — gán cho MỌI món trong request
     * này, giống flags. Optional; PUT sửa món KHÔNG đụng field này.
     */
    @Min(value = 0, message = "aiQuality phải từ 0 đến 15")
    @Max(value = 15, message = "aiQuality phải từ 0 đến 15")
    private Integer aiQuality;
}
