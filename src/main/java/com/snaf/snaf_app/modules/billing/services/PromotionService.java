package com.snaf.snaf_app.modules.billing.services;

import com.snaf.snaf_app.modules.billing.dto.request.UpdateFirstPurchasePromotionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.FirstPurchasePromotionResponse;

import java.util.UUID;

/** Admin bật/tắt và chỉnh % khuyến mãi lần nạp đầu gói MONTHLY. */
public interface PromotionService {

    FirstPurchasePromotionResponse getFirstPurchase();

    FirstPurchasePromotionResponse updateFirstPurchase(UUID adminId, UpdateFirstPurchasePromotionRequest request);
}
