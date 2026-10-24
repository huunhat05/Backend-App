package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.response.PlanItemResponse;
import com.snaf.snaf_app.modules.billing.dto.response.PlansResponse;
import com.snaf.snaf_app.modules.billing.dto.response.PriceQuote;
import com.snaf.snaf_app.modules.billing.entity.Promotion;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.repository.PromotionRepository;
import com.snaf.snaf_app.modules.billing.services.PricingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Đủ điều kiện giảm giá = account CHƯA TỪNG có đơn PAID (gói admin tặng — SubscriptionSource.ADMIN —
 * không tính là đã mua). Chỉ áp dụng cho MONTHLY.
 */
@Service
@RequiredArgsConstructor
public class PricingServiceImpl implements PricingService {

    private final BillingConfig billingConfig;
    private final PaymentOrderRepository orderRepository;
    private final PromotionRepository promotionRepository;

    @Override
    @Transactional(readOnly = true)
    public PriceQuote quote(UUID accountId, BillingCycle cycle) {
        return quote(cycle, activeFirstPurchasePromo(accountId));
    }

    @Override
    @Transactional(readOnly = true)
    public PlansResponse getPlans(UUID accountId) {
        Optional<Promotion> promo = activeFirstPurchasePromo(accountId);
        List<PlanItemResponse> plans = List.of(
                toItem(BillingCycle.MONTHLY, quote(BillingCycle.MONTHLY, promo)),
                toItem(BillingCycle.YEARLY, quote(BillingCycle.YEARLY, promo)));
        return PlansResponse.builder()
                .plans(plans)
                .firstPurchaseDiscountPercent(promo.map(Promotion::getDiscountPercent).orElse(null))
                .build();
    }

    /** Khuyến mãi đang bật và account chưa từng mua; rỗng nếu không áp dụng. */
    private Optional<Promotion> activeFirstPurchasePromo(UUID accountId) {
        Optional<Promotion> promo = promotionRepository.findById(Promotion.FIRST_PURCHASE_MONTHLY)
                .filter(Promotion::isEnabled);
        if (promo.isEmpty() || orderRepository.existsByAccountIdAndStatus(accountId, PaymentOrderStatus.PAID)) {
            return Optional.empty();
        }
        return promo;
    }

    private PriceQuote quote(BillingCycle cycle, Optional<Promotion> promo) {
        long original = billingConfig.amountOf(cycle);
        if (cycle != BillingCycle.MONTHLY || promo.isEmpty()) {
            return new PriceQuote(original, original, 0, null);
        }
        int percent = promo.get().getDiscountPercent();
        return new PriceQuote(discounted(original, percent), original, percent, promo.get().getCode());
    }

    /** round(original * (100 - percent) / 100) theo VND nguyên (long math, làm tròn nửa lên). */
    public static long discounted(long original, int percent) {
        return Math.round((double) (original * (100 - percent)) / 100);
    }

    private PlanItemResponse toItem(BillingCycle cycle, PriceQuote q) {
        return PlanItemResponse.builder()
                .cycle(cycle)
                .amount(q.amount())
                .originalAmount(q.originalAmount())
                .discountPercent(q.discountPercent())
                .days(billingConfig.daysOf(cycle))
                .promoLabel(q.discountPercent() > 0 ? "Giảm " + q.discountPercent() + "% lần nạp đầu" : null)
                .build();
    }
}
