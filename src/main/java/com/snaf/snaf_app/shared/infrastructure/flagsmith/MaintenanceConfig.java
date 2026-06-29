package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO ánh xạ từ feature_state_value của feature "maintenance_mode" trên Flagsmith.
 * Giá trị JSON ví dụ:
 * { "message": "Hệ thống đang bảo trì định kỳ", "allow_login": false }
 *
 * QUAN TRỌNG: thẩm quyền bật/tắt bảo trì là TOGGLE "Enabled" của feature trên Flagsmith
 * (đọc qua FlagsmithService.isFeatureEnabled), KHÔNG phải field trong JSON value.
 * JSON value chỉ chứa nội dung thông báo và cờ allow_login.
 */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MaintenanceConfig {

    private String message;

    @JsonProperty("allow_login")
    private boolean allowLogin;
}
