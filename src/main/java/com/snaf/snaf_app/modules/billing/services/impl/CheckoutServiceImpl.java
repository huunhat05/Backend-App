package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.request.CheckoutRequest;
import com.snaf.snaf_app.modules.billing.dto.response.CheckoutSessionResponse;
import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentMethod;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.dto.response.PriceQuote;
import com.snaf.snaf_app.modules.billing.services.CheckoutService;
import com.snaf.snaf_app.modules.billing.services.PricingService;
import com.snaf.snaf_app.modules.billing.util.OrderCodes;
import com.snaf.snaf_app.modules.billing.util.VietQrPayload;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

/**
 * Phiên checkout chuyển khoản QR qua SePay. Số tiền/số ngày lấy từ BillingConfig (server-side).
 * Mốc thời gian theo giờ VN (giống EntitlementServiceImpl.now()).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckoutServiceImpl implements CheckoutService {

    /** Đơn PENDING còn dưới ngưỡng này thì không tái sử dụng (user không kịp chuyển khoản). */
    private static final long MIN_REUSE_REMAINING_SECONDS = 60;
    private static final int MAX_ORDER_CODE_ATTEMPTS = 5;
    private static final String SEPAY_QR_IMAGE_BASE = "https://qr.sepay.vn/img";

    private final PaymentOrderRepository orderRepository;
    private final BillingConfig billingConfig;
    private final PricingService pricingService;
    private final RedisSupported redisSupported;

    @Override
    @Transactional
    public CheckoutSessionResponse createCheckout(UUID accountId, CheckoutRequest request) {
        BillingCycle cycle = parseCycle(request.getCycle());
        PaymentMethod method = parseMethod(request.getMethod());
        if (!billingConfig.isBankConfigured()) {
            log.error("Checkout bị từ chối: thiếu cấu hình SEPAY_ACCOUNT_NUMBER/SEPAY_BANK_CODE/SEPAY_BANK_BIN");
            throw new ApiException(ErrorCode.PAYMENT_NOT_CONFIGURED);
        }

        LocalDateTime now = now();
        // Giá hiện tại của user (có thể đang được khuyến mãi lần nạp đầu).
        PriceQuote price = pricingService.quote(accountId, cycle);

        // Đã có đơn PENDING còn hạn cùng cycle VÀ cùng số tiền → trả lại đơn đó (không tính rate limit).
        // Khác số tiền (bật/tắt khuyến mãi sau khi đơn được tạo) → hủy đơn cũ rồi tạo đơn mới.
        var reusable = orderRepository.findReusable(accountId, cycle, PaymentOrderStatus.PENDING,
                now.plusSeconds(MIN_REUSE_REMAINING_SECONDS));
        if (reusable.isPresent()) {
            PaymentOrder existing = reusable.get();
            if (existing.getAmount() == price.amount()) {
                return toResponse(existing, now);
            }
            orderRepository.cancelIfPending(existing.getId(), accountId, now, LocalDateTime.now());
            log.info("Hủy đơn PENDING {} (giá cũ {}) vì giá hiện tại là {}",
                    existing.getOrderCode(), existing.getAmount(), price.amount());
        }

        long created = redisSupported.incrementIfBelow(RedisKeys.checkoutRateLimitKey(accountId.toString()),
                billingConfig.getMaxCheckoutsPerHour(), RedisKeys.TTL_CHECKOUT_RATE_LIMIT);
        if (created < 0) {
            throw new ApiException(ErrorCode.CHECKOUT_RATE_LIMITED);
        }

        PaymentOrder order = orderRepository.save(PaymentOrder.builder()
                .accountId(accountId)
                .orderCode(newOrderCode())
                .cycle(cycle)
                .method(method)
                .amount(price.amount())
                .originalAmount(price.originalAmount())
                .promoCode(price.promoCode())
                .days(billingConfig.daysOf(cycle))
                .status(PaymentOrderStatus.PENDING)
                .expiresAt(now.plusMinutes(billingConfig.getCheckoutTtlMinutes()))
                .build());
        log.info("Tạo đơn thanh toán {} account={} cycle={} amount={}",
                order.getOrderCode(), accountId, cycle, order.getAmount());
        return toResponse(order, now);
    }

    @Override
    @Transactional
    public CheckoutSessionResponse getCheckout(UUID accountId, UUID checkoutId) {
        PaymentOrder order = findOwned(accountId, checkoutId);
        LocalDateTime now = now();
        // Hết hạn lười: UPDATE có điều kiện status = PENDING ở DB, không ghi đè PAID nếu webhook
        // vừa xử lý song song. Đọc lại sau khi update (clearAutomatically).
        if (order.getStatus() == PaymentOrderStatus.PENDING && !order.getExpiresAt().isAfter(now)
                && orderRepository.expireIfDue(checkoutId, now, LocalDateTime.now()) > 0) {
            order = findOwned(accountId, checkoutId);
        }
        return toResponse(order, now);
    }

    @Override
    @Transactional
    public CheckoutSessionResponse cancelCheckout(UUID accountId, UUID checkoutId) {
        PaymentOrder order = findOwned(accountId, checkoutId);
        LocalDateTime now = now();
        if (order.getStatus() == PaymentOrderStatus.PENDING
                && orderRepository.cancelIfPending(checkoutId, accountId, now, LocalDateTime.now()) > 0) {
            order = findOwned(accountId, checkoutId);
        }
        return toResponse(order, now);
    }

    private PaymentOrder findOwned(UUID accountId, UUID checkoutId) {
        return orderRepository.findByIdAndAccountId(checkoutId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHECKOUT_NOT_FOUND));
    }

    /** Sinh mã đơn chưa tồn tại; unique constraint ở DB là chốt chặn cuối. */
    private String newOrderCode() {
        for (int i = 0; i < MAX_ORDER_CODE_ATTEMPTS; i++) {
            String code = OrderCodes.generate();
            if (!orderRepository.existsByOrderCode(code)) {
                return code;
            }
            log.warn("Trùng mã đơn {}, sinh lại", code);
        }
        throw new ApiException(ErrorCode.INTERNAL_SERVER_ERROR);
    }

    private CheckoutSessionResponse toResponse(PaymentOrder order, LocalDateTime now) {
        String note = OrderCodes.transferNote(order.getOrderCode());
        String accountNumber = billingConfig.getSepayAccountNumber();
        String bankCode = billingConfig.getSepayBankCode();
        long original = order.getOriginalAmount() != null ? order.getOriginalAmount() : order.getAmount();
        long remaining = order.getStatus() == PaymentOrderStatus.PENDING
                ? Math.max(0, Duration.between(now, order.getExpiresAt()).getSeconds())
                : 0;

        return CheckoutSessionResponse.builder()
                .id(order.getId().toString())
                .cycle(order.getCycle())
                .method(order.getMethod())
                .amount(order.getAmount())
                .originalAmount(original)
                .discountPercent(order.getPromoCode() == null || original <= 0 ? 0
                        : (int) Math.round(100.0 * (original - order.getAmount()) / original))
                .expiresAt(order.getExpiresAt().truncatedTo(ChronoUnit.SECONDS))
                .expiresInSeconds(remaining)
                .serverTime(now.truncatedTo(ChronoUnit.SECONDS))
                .qrPayload(VietQrPayload.build(billingConfig.getSepayBankBin(), accountNumber,
                        order.getAmount(), note))
                .qrImageUrl(SEPAY_QR_IMAGE_BASE
                        + "?acc=" + encode(accountNumber)
                        + "&bank=" + encode(bankCode)
                        + "&amount=" + order.getAmount()
                        + "&des=" + encode(note))
                .bankName(bankCode)
                .accountNumber(accountNumber)
                .accountName(billingConfig.getSepayAccountName())
                .transferNote(note)
                .status(order.getStatus())
                .paidAt(order.getPaidAt())
                .build();
    }

    private static BillingCycle parseCycle(String raw) {
        try {
            return BillingCycle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.INVALID_BILLING_CYCLE);
        }
    }

    private static PaymentMethod parseMethod(String raw) {
        try {
            return PaymentMethod.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ApiException(ErrorCode.PAYMENT_METHOD_UNSUPPORTED);
        }
    }

    /** URL-encode cho query string; dùng %20 thay vì "+" cho khoảng trắng. */
    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(DateUtils.VN_ZONE);
    }
}
