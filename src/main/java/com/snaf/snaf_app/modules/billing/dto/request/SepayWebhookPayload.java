package com.snaf.snaf_app.modules.billing.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

/**
 * Body webhook SePay (chỉ parse SAU khi đã verify chữ ký trên raw body).
 * code có thể null (không cấu hình "cấu trúc mã thanh toán" trên SePay) → tự tìm mã đơn trong
 * content/description.
 */
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class SepayWebhookPayload {
    /** id giao dịch phía SePay — khóa idempotency. */
    private Long id;
    private String gateway;
    /** "yyyy-MM-dd HH:mm:ss" (giờ VN). */
    private String transactionDate;
    private String accountNumber;
    private String subAccount;
    private String code;
    private String content;
    /** "in" | "out". */
    private String transferType;
    private String description;
    private Long transferAmount;
    private Long accumulated;
    private String referenceCode;
}
