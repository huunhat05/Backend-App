package com.snaf.snaf_app.modules.billing.services.impl;

import com.snaf.snaf_app.modules.billing.config.BillingConfig;
import com.snaf.snaf_app.modules.billing.dto.request.SepayWebhookPayload;
import com.snaf.snaf_app.modules.billing.repository.PaymentTransactionRepository;
import com.snaf.snaf_app.modules.billing.services.SepayWebhookService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Webhook SePay: verify chữ ký trên RAW body → parse JSON → ghi nhận giao dịch (idempotent theo
 * sepay_id) → khớp đơn & cấp Pro (SepayPaymentProcessor, 1 transaction).
 *
 * Idempotency 2 lớp: (1) existsBySepayId trước khi xử lý (đường nhanh cho SePay retry);
 * (2) UNIQUE(sepay_id) ở DB — 2 webhook trùng chạy song song thì bản sau insert lỗi unique,
 * cả transaction của nó rollback (không cấp Pro lần 2) → coi như đã xử lý, trả success.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SepayWebhookServiceImpl implements SepayWebhookService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";

    private final BillingConfig billingConfig;
    private final PaymentTransactionRepository transactionRepository;
    private final SepayPaymentProcessor paymentProcessor;
    private final ObjectMapper objectMapper;

    @Override
    public boolean verifySignature(byte[] rawBody, String signatureHeader, String timestampHeader) {
        String secret = billingConfig.getSepayWebhookSecret();
        if (secret == null || secret.isBlank()) {
            log.error("Webhook SePay bị từ chối: chưa cấu hình SEPAY_WEBHOOK_SECRET");
            return false;
        }
        if (rawBody == null || signatureHeader == null || timestampHeader == null) {
            log.warn("Webhook SePay thiếu body/X-SePay-Signature/X-SePay-Timestamp");
            return false;
        }

        String timestamp = timestampHeader.trim();
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException ex) {
            log.warn("Webhook SePay: X-SePay-Timestamp không hợp lệ");
            return false;
        }
        long nowSeconds = Instant.now().getEpochSecond();
        if (Math.abs(nowSeconds - ts) > billingConfig.getSepayWebhookToleranceSeconds()) {
            log.warn("Webhook SePay: timestamp lệch quá {}s (ts={}, now={})",
                    billingConfig.getSepayWebhookToleranceSeconds(), ts, nowSeconds);
            return false;
        }

        String expected;
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            // Ký trên bytes gốc: timestamp + "." + rawBody — KHÔNG re-serialize JSON.
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            mac.update(rawBody);
            expected = SIGNATURE_PREFIX + HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Không khởi tạo được HMAC-SHA256", ex);
        }

        String received = signatureHeader.trim().toLowerCase(Locale.ROOT);
        boolean ok = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                received.getBytes(StandardCharsets.US_ASCII));
        if (!ok) {
            log.warn("Webhook SePay: sai chữ ký");
        }
        return ok;
    }

    @Override
    public void handle(byte[] rawBody) {
        String raw = new String(rawBody, StandardCharsets.UTF_8);
        SepayWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, SepayWebhookPayload.class);
        } catch (JacksonException ex) {
            // Body đã ký hợp lệ nhưng không parse được → retry cũng vô ích, ghi log để xử lý tay.
            log.error("Webhook SePay: body không phải JSON hợp lệ, bỏ qua. raw={}", abbreviate(raw));
            return;
        }
        if (payload == null || payload.getId() == null) {
            log.error("Webhook SePay: thiếu id giao dịch, bỏ qua. raw={}", abbreviate(raw));
            return;
        }

        if (transactionRepository.existsBySepayId(payload.getId())) {
            log.info("Webhook SePay: giao dịch {} đã xử lý trước đó (retry/trùng), bỏ qua", payload.getId());
            return;
        }

        try {
            paymentProcessor.process(payload, raw);
        } catch (DataIntegrityViolationException ex) {
            // Webhook trùng chạy song song: bản kia đã commit dòng sepay_id này.
            if (transactionRepository.existsBySepayId(payload.getId())) {
                log.info("Webhook SePay: giao dịch {} đã được xử lý song song, bỏ qua", payload.getId());
                return;
            }
            throw ex;
        }
    }

    private static String abbreviate(String s) {
        return s.length() <= 2000 ? s : s.substring(0, 2000) + "...";
    }
}
