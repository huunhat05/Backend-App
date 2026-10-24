package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.response.PlansResponse;
import com.snaf.snaf_app.modules.billing.dto.response.PriceQuote;
import com.snaf.snaf_app.modules.billing.entity.Promotion;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.repository.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

/** Giá lần nạp đầu: chỉ MONTHLY, chỉ khi bật và account chưa có đơn PAID. */
@ExtendWith(MockitoExtension.class)
class PricingServiceImplTest {

    private static final UUID ACCOUNT = UUID.randomUUID();

    @Mock
    private PaymentOrderRepository orderRepository;
    @Mock
    private PromotionRepository promotionRepository;

    private BillingConfig billingConfig;
    private PricingServiceImpl service;

    @BeforeEach
    void setUp() {
        billingConfig = new BillingConfig();
        ReflectionTestUtils.setField(billingConfig, "monthlyAmount", 69000L);
        ReflectionTestUtils.setField(billingConfig, "monthlyDays", 30);
        ReflectionTestUtils.setField(billingConfig, "yearlyAmount", 559000L);
        ReflectionTestUtils.setField(billingConfig, "yearlyDays", 365);
        service = new PricingServiceImpl(billingConfig, orderRepository, promotionRepository);
        lenient().when(orderRepository.existsByAccountIdAndStatus(ACCOUNT, PaymentOrderStatus.PAID)).thenReturn(false);
    }

    private void promo(boolean enabled, int percent) {
        lenient().when(promotionRepository.findById(Promotion.FIRST_PURCHASE_MONTHLY)).thenReturn(Optional.of(
                Promotion.builder().code(Promotion.FIRST_PURCHASE_MONTHLY).enabled(enabled)
                        .discountPercent(percent).build()));
    }

    @Test
    void eligibleMonthly_getsDiscount() {
        promo(true, 50);
        PriceQuote q = service.quote(ACCOUNT, BillingCycle.MONTHLY);
        assertThat(q.amount()).isEqualTo(34500);
        assertThat(q.originalAmount()).isEqualTo(69000);
        assertThat(q.discountPercent()).isEqualTo(50);
        assertThat(q.promoCode()).isEqualTo("FIRST_PURCHASE_MONTHLY");
    }

    @Test
    void notEligible_alreadyPaid_fullPrice() {
        promo(true, 50);
        lenient().when(orderRepository.existsByAccountIdAndStatus(ACCOUNT, PaymentOrderStatus.PAID)).thenReturn(true);
        PriceQuote q = service.quote(ACCOUNT, BillingCycle.MONTHLY);
        assertThat(q.amount()).isEqualTo(69000);
        assertThat(q.discountPercent()).isZero();
        assertThat(q.promoCode()).isNull();
        assertThat(service.getPlans(ACCOUNT).getFirstPurchaseDiscountPercent()).isNull();
    }

    @Test
    void disabled_fullPrice() {
        promo(false, 50);
        PriceQuote q = service.quote(ACCOUNT, BillingCycle.MONTHLY);
        assertThat(q.amount()).isEqualTo(69000);
        assertThat(q.promoCode()).isNull();
        assertThat(service.getPlans(ACCOUNT).getFirstPurchaseDiscountPercent()).isNull();
    }

    @Test
    void missingPromotionRow_fullPrice() {
        lenient().when(promotionRepository.findById(Promotion.FIRST_PURCHASE_MONTHLY)).thenReturn(Optional.empty());
        assertThat(service.quote(ACCOUNT, BillingCycle.MONTHLY).amount()).isEqualTo(69000);
    }

    @Test
    void yearly_neverDiscounted() {
        promo(true, 50);
        PriceQuote q = service.quote(ACCOUNT, BillingCycle.YEARLY);
        assertThat(q.amount()).isEqualTo(559000);
        assertThat(q.originalAmount()).isEqualTo(559000);
        assertThat(q.discountPercent()).isZero();
        assertThat(q.promoCode()).isNull();
    }

    @Test
    void rounding_toWholeVnd() {
        // 69000 * 67 / 100 = 46230 (chẵn); 69000 * 33 / 100 = 22770; dùng giá lẻ để kiểm tra làm tròn nửa lên.
        assertThat(PricingServiceImpl.discounted(69000, 50)).isEqualTo(34500);
        assertThat(PricingServiceImpl.discounted(69001, 50)).isEqualTo(34501); // 34500.5 -> 34501
        assertThat(PricingServiceImpl.discounted(69001, 90)).isEqualTo(6900);  // 6900.1 -> 6900
        assertThat(PricingServiceImpl.discounted(69000, 1)).isEqualTo(68310);
    }

    @Test
    void getPlans_shape() {
        promo(true, 50);
        PlansResponse r = service.getPlans(ACCOUNT);
        assertThat(r.getFirstPurchaseDiscountPercent()).isEqualTo(50);
        assertThat(r.getPlans()).hasSize(2);
        assertThat(r.getPlans().get(0).getCycle()).isEqualTo(BillingCycle.MONTHLY);
        assertThat(r.getPlans().get(0).getAmount()).isEqualTo(34500);
        assertThat(r.getPlans().get(0).getDays()).isEqualTo(30);
        assertThat(r.getPlans().get(0).getPromoLabel()).isEqualTo("Giảm 50% lần nạp đầu");
        assertThat(r.getPlans().get(1).getAmount()).isEqualTo(559000);
        assertThat(r.getPlans().get(1).getPromoLabel()).isNull();
    }
}
