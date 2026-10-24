package com.snaf.snaf_app.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FirstPurchasePromotionResponse {
    private boolean enabled;
    private int discountPercent;
    /** Giá gốc gói MONTHLY. */
    private long monthlyAmount;
    /** Giá MONTHLY sau khi giảm discountPercent. */
    private long discountedAmount;
    private LocalDateTime updatedAt;
}
