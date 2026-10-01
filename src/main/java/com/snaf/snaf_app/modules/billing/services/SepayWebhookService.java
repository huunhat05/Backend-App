package com.snaf.snaf_app.modules.billing.services;

public interface SepayWebhookService {

    /**
     * Verify HMAC trên RAW body: X-SePay-Signature = "sha256=" + hex(HMAC_SHA256(secret,
     * timestamp + "." + rawBody)), |now - timestamp| <= tolerance. So sánh constant-time.
     */
    boolean verifySignature(byte[] rawBody, String signatureHeader, String timestampHeader);

    /**
     * Xử lý body đã verify. Trả bình thường cho mọi trường hợp đã nhận/cố ý bỏ qua (tiền ra,
     * không khớp mã, trùng) → controller trả 200 {"success": true}. Chỉ ném exception khi lỗi
     * bất ngờ → 5xx để SePay retry.
     */
    void handle(byte[] rawBody);
}
