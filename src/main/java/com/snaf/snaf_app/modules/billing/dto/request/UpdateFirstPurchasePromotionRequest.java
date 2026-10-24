package com.snaf.snaf_app.modules.billing.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class UpdateFirstPurchasePromotionRequest {

    @NotNull(message = "enabled không được để trống")
    private Boolean enabled;

    @NotNull(message = "discountPercent không được để trống")
    @Min(value = 1, message = "Phần trăm giảm tối thiểu là 1")
    @Max(value = 90, message = "Phần trăm giảm tối đa là 90")
    private Integer discountPercent;
}
