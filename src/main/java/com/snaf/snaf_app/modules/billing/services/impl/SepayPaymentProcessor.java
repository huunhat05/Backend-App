package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.request.SepayWebhookPayload;
import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.entity.PaymentTransaction;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.modules.billing.repository.PaymentTransactionRepository;
import com.snaf.snaf_app.modules.billing.util.OrderCodes;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Xử lý 1 giao dịch webhook SePay trong 1 transaction: ghi payment_transactions (insert TRƯỚC
 * để UNIQUE(sepay_id) chặn xử lý trùng) → khớp mã đơn → khóa đơn (FOR UPDATE) → set PAID + cấp
 * Pro. Lỗi bất kỳ → rollback toàn bộ (kể cả dòng giao dịch) để SePay retry xử lý lại từ đầu.
 *
 * Tách bean riêng (không gọi nội bộ từ SepayWebhookServiceImpl) để @Transactional qua proxy có hiệu lực.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SepayPaymentProcessor {

    private static final DateTimeFormatter SEPAY_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int NOTE_MAX_LENGTH = 255;

    private final PaymentTransactionRepository transactionRepository;
    private final PaymentOrderRepository orderRepository;
    private final EntitlementService entitlementService;
    private final BillingConfig billingConfig;

    @Transactional
    public void process(SepayWebhookPayload payload, String rawPayload) {
        long amount = payload.getTransferAmount() != null ? payload.getTransferAmount() : 0L;
        PaymentTransaction tx = transactionRepository.saveAndFlush(PaymentTransaction.builder()
                .sepayId(payload.getId())
                .gateway(truncate(payload.getGateway(), 100))
                .transferType(truncate(payload.getTransferType(), 10))
                .amount(amount)
                .content(payload.getContent())
                .accountNumber(truncate(payload.getAccountNumber(), 50))
                .referenceCode(truncate(payload.getReferenceCode(), 100))
                .transactionDate(parseDate(payload.getTransactionDate()))
                .rawPayload(rawPayload)
                .status(PaymentTransactionStatus.UNMATCHED)
                .build());

        if (!"in".equalsIgnoreCase(trim(payload.getTransferType()))) {
            tx.setStatus(PaymentTransactionStatus.IGNORED);
            log.info("SePay {}: giao dịch tiền ra, bỏ qua", payload.getId());
            return;
        }
        if (!isOurAccount(payload)) {
            tx.setStatus(PaymentTransactionStatus.IGNORED);
            log.warn("SePay {}: tài khoản nhận {} không khớp cấu hình, bỏ qua",
                    payload.getId(), payload.getAccountNumber());
            return;
        }

        Optional<PaymentOrder> matched = findOrder(payload);
        if (matched.isEmpty()) {
            log.warn("SePay {}: tiền vào {} VND nhưng không khớp mã đơn nào (ref={}), cần đối soát tay",
                    payload.getId(), amount, payload.getReferenceCode());
            return; // giữ UNMATCHED
        }

        PaymentOrder order = matched.get();
        tx.setOrderId(order.getId());

        if (order.getStatus() == PaymentOrderStatus.PAID) {
            tx.setStatus(PaymentTransactionStatus.DUPLICATE);
            log.warn("SePay {}: đơn {} đã PAID (bởi giao dịch {}), ghi nhận chuyển trùng {} VND — cần hoàn tiền tay",
                    payload.getId(), order.getOrderCode(), order.getSepayTransactionId(), amount);
            return;
        }
        if (amount < order.getAmount()) {
            tx.setStatus(PaymentTransactionStatus.UNDERPAID);
            log.warn("SePay {}: đơn {} chuyển thiếu ({} < {} VND), không cấp Pro — cần xử lý tay",
                    payload.getId(), order.getOrderCode(), amount, order.getAmount());
            return;
        }

        // PENDING, hoặc EXPIRED/CANCELED nhưng tiền về muộn — user thật sự đã trả → vẫn cấp.
        PaymentOrderStatus previous = order.getStatus();
        settle(order, tx, "SePay " + nullToEmpty(payload.getReferenceCode()) + " " + order.getOrderCode());
        if (amount > order.getAmount()) {
            tx.setStatus(PaymentTransactionStatus.OVERPAID);
            log.warn("SePay {}: đơn {} chuyển dư {} VND — cần hoàn phần dư", payload.getId(),
                    order.getOrderCode(), amount - order.getAmount());
        } else {
            tx.setStatus(PaymentTransactionStatus.MATCHED);
        }

        log.info("SePay {}: đơn {} ({}) PAID {} VND (trước đó {}), cấp {} ngày Pro cho account {}",
                payload.getId(), order.getOrderCode(), order.getCycle(), amount, previous,
                order.getDays(), order.getAccountId());
    }

    /**
     * Đơn (đã khóa FOR UPDATE, chưa PAID) → PAID gắn với giao dịch `tx` + cấp Pro. Dùng chung cho
     * webhook và admin gán tay (AdminPaymentServiceImpl) — chạy trong transaction của caller.
     * Không đổi tx.status: caller tự quyết (MATCHED/OVERPAID, hoặc giữ nguyên khi gán tay).
     */
    public void settle(PaymentOrder order, PaymentTransaction tx, String note) {
        order.setStatus(PaymentOrderStatus.PAID);
        order.setPaidAt(LocalDateTime.now(DateUtils.VN_ZONE));
        order.setSepayTransactionId(tx.getSepayId());
        tx.setOrderId(order.getId());
        // Đã mua → không còn đủ điều kiện giảm giá lần đầu: hủy các đơn PENDING khác đang mang mã KM.
        LocalDateTime now = LocalDateTime.now(DateUtils.VN_ZONE);
        int canceled = orderRepository.cancelOtherPendingPromoOrders(order.getAccountId(), order.getId(), now, now);
        if (canceled > 0) {
            log.info("Hủy {} đơn PENDING có khuyến mãi của account {} sau khi đơn {} PAID",
                    canceled, order.getAccountId(), order.getOrderCode());
        }
        entitlementService.grant(order.getAccountId(), order.getDays(), SubscriptionSource.PAYMENT,
                truncate(note, NOTE_MAX_LENGTH));
    }

    /** Tìm mã đơn theo thứ tự code → content → description; khóa đơn đầu tiên tồn tại. */
    private Optional<PaymentOrder> findOrder(SepayWebhookPayload payload) {
        Set<String> candidates = new LinkedHashSet<>();
        candidates.addAll(OrderCodes.extractCandidates(payload.getCode()));
        candidates.addAll(OrderCodes.extractCandidates(payload.getContent()));
        candidates.addAll(OrderCodes.extractCandidates(payload.getDescription()));
        for (String code : candidates) {
            Optional<PaymentOrder> order = orderRepository.findByOrderCodeForUpdate(code);
            if (order.isPresent()) {
                return order;
            }
        }
        return Optional.empty();
    }

    /** Tài khoản nhận phải là tài khoản đã cấu hình (so cả accountNumber và subAccount/VA). */
    private boolean isOurAccount(SepayWebhookPayload payload) {
        String configured = trim(billingConfig.getSepayAccountNumber());
        if (configured.isEmpty()) {
            return false;
        }
        return configured.equals(trim(payload.getAccountNumber()))
                || configured.equals(trim(payload.getSubAccount()));
    }

    private static LocalDateTime parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDateTime.parse(raw.trim(), SEPAY_DATE_FORMAT);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
