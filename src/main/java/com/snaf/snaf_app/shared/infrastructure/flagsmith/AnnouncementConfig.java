package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO ánh xạ từ feature_state_value của feature "app_announcement" trên Flagsmith.
 * Giá trị JSON ví dụ:
 * { "id": "notice_01", "title": "...", "message": "...", "action_url": "..." }
 *
 * QUAN TRỌNG: thẩm quyền hiển thị thông báo là TOGGLE "Enabled" của feature trên Flagsmith
 * (đọc qua FlagsmithService.isFeatureEnabled), KHÔNG phải field trong JSON value.
 */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AnnouncementConfig {

    private String id;

    private String title;

    private String message;

    @JsonProperty("action_url")
    private String actionUrl;
}
