package com.snaf.snaf_app.modules.billing.services;

import com.snaf.snaf_app.modules.billing.dto.response.PlansResponse;
import com.snaf.snaf_app.modules.billing.dto.response.PriceQuote;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;

import java.util.UUID;

/** Nguồn giá DUY NHẤT cho GET /billing/plans và checkout. */
public interface PricingService {

    /** Giá của account cho 1 cycle (khuyến mãi lần nạp đầu chỉ áp dụng MONTHLY). */
    PriceQuote quote(UUID accountId, BillingCycle cycle);

    /** Bảng giá các gói cho account. */
    PlansResponse getPlans(UUID accountId);
}
