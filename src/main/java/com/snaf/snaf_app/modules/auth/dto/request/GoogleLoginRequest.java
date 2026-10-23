package com.snaf.snaf_app.modules.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GoogleLoginRequest {

    @NotBlank(message = "idToken không được để trống")
    private String idToken;

    /** Nguồn đăng ký — chỉ áp dụng khi account được TẠO MỚI qua Google. */
    private AttributionRequest attribution;
}
