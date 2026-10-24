package com.snaf.snaf_app.modules.billing.dto.response;

import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PlanItemResponse {
    private BillingCycle cycle;
    /** VND phải trả (đã trừ khuyến mãi nếu có). */
    private long amount;
    private long originalAmount;
    /** 0 nếu không giảm. */
    private int discountPercent;
    private int days;
    /** Nhãn hiển thị, null nếu không có khuyến mãi. */
    private String promoLabel;
}
