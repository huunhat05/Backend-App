package com.snaf.snaf_app.modules.profile.dto.request;

import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.Period;

/** Body PUT /profile (upsert) — xem contract B1. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateProfileRequest {

    @Size(max = 100, message = "Họ tên tối đa 100 ký tự")
    private String fullName;

    @NotNull(message = "Ngày sinh không được để trống")
    private LocalDate dob;

    @NotNull(message = "Giới tính không được để trống")
    private Gender gender;

    @NotNull(message = "Chiều cao không được để trống")
    @DecimalMin(value = "100", message = "Chiều cao phải từ 100 đến 250 cm")
    @DecimalMax(value = "250", message = "Chiều cao phải từ 100 đến 250 cm")
    private Double heightCm;

    @NotNull(message = "Cân nặng không được để trống")
    @DecimalMin(value = "30", message = "Cân nặng phải từ 30 đến 300 kg")
    @DecimalMax(value = "300", message = "Cân nặng phải từ 30 đến 300 kg")
    private Double weightKg;

    @NotNull(message = "Mức độ vận động không được để trống")
    private ActivityLevel activityLevel;

    @NotNull(message = "Mục tiêu không được để trống")
    private Goal goal;

    @DecimalMin(value = "30", message = "Cân nặng mục tiêu phải từ 30 đến 300 kg")
    @DecimalMax(value = "300", message = "Cân nặng mục tiêu phải từ 30 đến 300 kg")
    private Double targetWeightKg;

    /**
     * Tuổi 13..100 (contract) — phụ thuộc "hôm nay" nên không thể biểu diễn bằng
     * @Past/@PastOrPresent thông thường; check thủ công qua @AssertTrue (vẫn đi qua
     * MethodArgumentNotValidException → 400 validation_error như cơ chế validate hiện có).
     * dob == null bỏ qua ở đây — đã có @NotNull xử lý riêng.
     */
    @AssertTrue(message = "Tuổi phải từ 13 đến 100")
    private boolean isDobInAllowedAgeRange() {
        if (dob == null) {
            return true;
        }
        int age = Period.between(dob, DateUtils.today()).getYears();
        return age >= 13 && age <= 100;
    }
}
