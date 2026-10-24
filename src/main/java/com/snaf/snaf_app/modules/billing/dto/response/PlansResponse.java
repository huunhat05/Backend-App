package com.snaf.snaf_app.modules.billing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** GET /billing/plans — giá theo từng user (không được cache chung). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PlansResponse {
    private List<PlanItemResponse> plans;
    /** % giảm lần nạp đầu; null nếu user không đủ điều kiện hoặc khuyến mãi đang tắt. */
    private Integer firstPurchaseDiscountPercent;
}
