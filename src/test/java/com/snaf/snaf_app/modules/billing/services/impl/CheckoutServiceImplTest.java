package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.request.CheckoutRequest;
import com.snaf.snaf_app.modules.billing.dto.response.CheckoutSessionResponse;
import com.snaf.snaf_app.modules.billing.dto.response.PriceQuote;
import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentMethod;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.services.PricingService;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Checkout: giá từ PricingService; chỉ tái sử dụng đơn PENDING khi cùng số tiền, ngược lại hủy đơn cũ. */
@ExtendWith(MockitoExtension.class)
class CheckoutServiceImplTest {

    private static final UUID ACCOUNT = UUID.randomUUID();

    @Mock
    private PaymentOrderRepository orderRepository;
    @Mock
    private PricingService pricingService;
    @Mock
    private RedisSupported redisSupported;

    private CheckoutServiceImpl service;

    @BeforeEach
    void setUp() {
        BillingConfig config = new BillingConfig();
        ReflectionTestUtils.setField(config, "sepayBankCode", "VietinBank");
        ReflectionTestUtils.setField(config, "sepayBankBin", "970415");
        ReflectionTestUtils.setField(config, "sepayAccountNumber", "123456789");
        ReflectionTestUtils.setField(config, "sepayAccountName", "SNAF");
        ReflectionTestUtils.setField(config, "monthlyDays", 30);
        ReflectionTestUtils.setField(config, "yearlyDays", 365);
        ReflectionTestUtils.setField(config, "checkoutTtlMinutes", 15);
        ReflectionTestUtils.setField(config, "maxCheckoutsPerHour", 5);
        service = new CheckoutServiceImpl(orderRepository, config, pricingService, redisSupported);
    }

    private static CheckoutRequest request() {
        CheckoutRequest r = new CheckoutRequest();
        r.setCycle("MONTHLY");
        r.setMethod("BANK_QR");
        return r;
    }

    private static PaymentOrder pending(long amount, Long original, String promo) {
        return PaymentOrder.builder()
                .id(UUID.randomUUID())
                .accountId(ACCOUNT)
                .orderCode("SNAFABCD1234")
                .cycle(BillingCycle.MONTHLY)
                .method(PaymentMethod.BANK_QR)
                .amount(amount)
                .originalAmount(original)
                .promoCode(promo)
                .days(30)
                .status(PaymentOrderStatus.PENDING)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .build();
    }

    @Test
    void reuse_whenPendingAmountMatchesCurrentPrice() {
        when(pricingService.quote(ACCOUNT, BillingCycle.MONTHLY))
                .thenReturn(new PriceQuote(34500, 69000, 50, "FIRST_PURCHASE_MONTHLY"));
        PaymentOrder existing = pending(34500, 69000L, "FIRST_PURCHASE_MONTHLY");
        when(orderRepository.findReusable(eq(ACCOUNT), eq(BillingCycle.MONTHLY), eq(PaymentOrderStatus.PENDING),
                any())).thenReturn(Optional.of(existing));

        CheckoutSessionResponse res = service.createCheckout(ACCOUNT, request());

        assertThat(res.getId()).isEqualTo(existing.getId().toString());
        assertThat(res.getAmount()).isEqualTo(34500);
        assertThat(res.getOriginalAmount()).isEqualTo(69000);
        assertThat(res.getDiscountPercent()).isEqualTo(50);
        verify(orderRepository, never()).cancelIfPending(any(), any(), any(), any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelStaleAndCreateNew_whenPromoNoLongerApplies() {
        when(pricingService.quote(ACCOUNT, BillingCycle.MONTHLY))
                .thenReturn(new PriceQuote(69000, 69000, 0, null));
        PaymentOrder stale = pending(34500, 69000L, "FIRST_PURCHASE_MONTHLY");
        when(orderRepository.findReusable(eq(ACCOUNT), eq(BillingCycle.MONTHLY), eq(PaymentOrderStatus.PENDING),
                any())).thenReturn(Optional.of(stale));
        when(redisSupported.incrementIfBelow(anyString(), anyLong(), anyLong())).thenReturn(1L);
        when(orderRepository.existsByOrderCode(anyString())).thenReturn(false);
        when(orderRepository.save(any(PaymentOrder.class))).thenAnswer(inv -> {
            PaymentOrder o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            return o;
        });

        CheckoutSessionResponse res = service.createCheckout(ACCOUNT, request());

        verify(orderRepository).cancelIfPending(eq(stale.getId()), eq(ACCOUNT), any(), any());
        ArgumentCaptor<PaymentOrder> saved = ArgumentCaptor.forClass(PaymentOrder.class);
        verify(orderRepository).save(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualTo(69000);
        assertThat(saved.getValue().getOriginalAmount()).isEqualTo(69000);
        assertThat(saved.getValue().getPromoCode()).isNull();
        assertThat(res.getId()).isNotEqualTo(stale.getId().toString());
        assertThat(res.getDiscountPercent()).isZero();
        assertThat(res.getOriginalAmount()).isEqualTo(69000);
    }

    @Test
    void cancelStaleAndCreateDiscounted_whenPromoTurnedOn() {
        when(pricingService.quote(ACCOUNT, BillingCycle.MONTHLY))
                .thenReturn(new PriceQuote(34500, 69000, 50, "FIRST_PURCHASE_MONTHLY"));
        PaymentOrder stale = pending(69000, null, null); // đơn cũ không có original_amount
        when(orderRepository.findReusable(eq(ACCOUNT), eq(BillingCycle.MONTHLY), eq(PaymentOrderStatus.PENDING),
                any())).thenReturn(Optional.of(stale));
        when(redisSupported.incrementIfBelow(anyString(), anyLong(), anyLong())).thenReturn(1L);
        when(orderRepository.save(any(PaymentOrder.class))).thenAnswer(inv -> {
            PaymentOrder o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            return o;
        });

        CheckoutSessionResponse res = service.createCheckout(ACCOUNT, request());

        verify(orderRepository).cancelIfPending(eq(stale.getId()), eq(ACCOUNT), any(), any());
        ArgumentCaptor<PaymentOrder> saved = ArgumentCaptor.forClass(PaymentOrder.class);
        verify(orderRepository).save(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualTo(34500);
        assertThat(saved.getValue().getOriginalAmount()).isEqualTo(69000);
        assertThat(saved.getValue().getPromoCode()).isEqualTo("FIRST_PURCHASE_MONTHLY");
        assertThat(res.getDiscountPercent()).isEqualTo(50);
    }

    @Test
    void legacyOrderWithoutOriginalAmount_reportsOriginalEqualsAmount() {
        when(pricingService.quote(ACCOUNT, BillingCycle.MONTHLY))
                .thenReturn(new PriceQuote(69000, 69000, 0, null));
        PaymentOrder legacy = pending(69000, null, null);
        when(orderRepository.findReusable(eq(ACCOUNT), eq(BillingCycle.MONTHLY), eq(PaymentOrderStatus.PENDING),
                any())).thenReturn(Optional.of(legacy));

        CheckoutSessionResponse res = service.createCheckout(ACCOUNT, request());

        assertThat(res.getOriginalAmount()).isEqualTo(69000);
        assertThat(res.getDiscountPercent()).isZero();
    }
}
