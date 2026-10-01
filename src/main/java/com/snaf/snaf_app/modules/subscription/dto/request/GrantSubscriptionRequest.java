package com.snaf.snaf_app.modules.subscription.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Admin cấp Pro tay (tặng, hỗ trợ khách, test) — nối tiếp sau hạn hiện tại nếu đang Pro. */
@Getter
@Setter
public class GrantSubscriptionRequest {
    @NotNull
    @Min(1)
    @Max(3660)
    private Integer days;

    @Size(max = 255)
    private String note;
}
