package com.snaf.snaf_app.modules.billing.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Admin đánh dấu đã xử lý giao dịch cần đối soát mà không gán đơn:
 * resolution = REFUNDED (đã chuyển trả qua app ngân hàng) hoặc DISMISSED (bỏ qua).
 * refundedAmount chỉ dùng với REFUNDED; bỏ trống → mặc định phần dư (OVERPAID) hoặc toàn bộ số tiền.
 */
@Getter
@Setter
public class ResolveTransactionRequest {
    @NotBlank
    private String resolution;

    @Min(1)
    private Long refundedAmount;

    @Size(max = 500)
    private String note;
}
