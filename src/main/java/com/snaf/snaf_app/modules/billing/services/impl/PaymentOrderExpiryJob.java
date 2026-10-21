package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.repository.PaymentOrderRepository;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Đóng các đơn PENDING đã quá hạn. Hết hạn lười trong {@code CheckoutServiceImpl.getCheckout}
 * chỉ chạy khi app còn hỏi trạng thái — user tắt app / rời màn thanh toán thì đơn nằm PENDING
 * mãi (trang đối soát admin hiện "Chờ thanh toán"). Tiền về muộn cho đơn EXPIRED vẫn được
 * {@link SepayPaymentProcessor} cấp Pro bình thường.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentOrderExpiryJob {

    private final PaymentOrderRepository orderRepository;

    @Scheduled(fixedDelayString = "${app.billing.expiry-job-interval-ms:60000}", initialDelay = 30_000)
    @Transactional
    // Lỗi DB tạm thời: Spring log lỗi và vẫn chạy lần kế tiếp (fixedDelay không dừng).
    public void expireDueOrders() {
        int expired = orderRepository.expireAllDue(LocalDateTime.now(DateUtils.VN_ZONE), LocalDateTime.now());
        if (expired > 0) {
            log.info("Đã chuyển {} đơn thanh toán quá hạn sang EXPIRED", expired);
        }
    }
}
