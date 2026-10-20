package com.snaf.snaf_app.modules.billing.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Admin gán giao dịch cần đối soát vào 1 đơn chưa PAID → đơn PAID + cấp Pro. */
@Getter
@Setter
public class MatchTransactionRequest {
    @NotBlank
    @Size(max = 20)
    private String orderCode;

    /** Bắt buộc true khi số tiền giao dịch nhỏ hơn giá đơn (chấp nhận nhận thiếu, vẫn cấp Pro). */
    private boolean acceptUnderpaid;

    @Size(max = 500)
    private String note;
}
