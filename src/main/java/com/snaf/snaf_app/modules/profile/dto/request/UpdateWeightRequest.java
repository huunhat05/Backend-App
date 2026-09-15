package com.snaf.snaf_app.modules.profile.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Body PUT /weights/{date} — xem contract B1. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateWeightRequest {

    @NotNull(message = "Cân nặng không được để trống")
    @DecimalMin(value = "30", message = "Cân nặng phải từ 30 đến 300 kg")
    @DecimalMax(value = "300", message = "Cân nặng phải từ 30 đến 300 kg")
    private Double weightKg;
}
