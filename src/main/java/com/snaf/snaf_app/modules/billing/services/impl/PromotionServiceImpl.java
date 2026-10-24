package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.request.UpdateFirstPurchasePromotionRequest;
import com.snaf.snaf_app.modules.billing.dto.response.FirstPurchasePromotionResponse;
import com.snaf.snaf_app.modules.billing.entity.Promotion;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.repository.PromotionRepository;
import com.snaf.snaf_app.modules.billing.services.PromotionService;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionServiceImpl implements PromotionService {

    private final PromotionRepository promotionRepository;
    private final BillingConfig billingConfig;

    @Override
    @Transactional(readOnly = true)
    public FirstPurchasePromotionResponse getFirstPurchase() {
        return toResponse(load());
    }

    @Override
    @Transactional
    public FirstPurchasePromotionResponse updateFirstPurchase(UUID adminId, UpdateFirstPurchasePromotionRequest request) {
        Promotion promo = load();
        promo.setEnabled(request.getEnabled());
        promo.setDiscountPercent(request.getDiscountPercent());
        promo.setUpdatedAt(LocalDateTime.now(DateUtils.VN_ZONE));
        promo.setUpdatedBy(adminId);
        promotionRepository.save(promo);
        log.info("Admin {} cập nhật khuyến mãi {}: enabled={} discountPercent={}",
                adminId, promo.getCode(), promo.isEnabled(), promo.getDiscountPercent());
        return toResponse(promo);
    }

    /** Dòng seed của V20; nếu bị xóa tay thì dùng bản mặc định (tắt) — lần PUT đầu sẽ tạo lại. */
    private Promotion load() {
        return promotionRepository.findById(Promotion.FIRST_PURCHASE_MONTHLY)
                .orElseGet(() -> Promotion.builder()
                        .code(Promotion.FIRST_PURCHASE_MONTHLY)
                        .enabled(false)
                        .discountPercent(50)
                        .build());
    }

    private FirstPurchasePromotionResponse toResponse(Promotion promo) {
        long monthly = billingConfig.amountOf(BillingCycle.MONTHLY);
        return FirstPurchasePromotionResponse.builder()
                .enabled(promo.isEnabled())
                .discountPercent(promo.getDiscountPercent())
                .monthlyAmount(monthly)
                .discountedAmount(PricingServiceImpl.discounted(monthly, promo.getDiscountPercent()))
                .updatedAt(promo.getUpdatedAt())
                .build();
    }
}
