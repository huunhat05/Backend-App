package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DTO ánh xạ từ feature_state_value của feature "app_update_config" trên Flagsmith.
 * Giá trị JSON ví dụ:
 * { "latest_version": "1.0.0", "title": "...", "description": "...",
 *   "update_url": "...", "force_update": false }
 */
@Getter
@Setter
@NoArgsConstructor
public class AppUpdateConfig {

    @JsonProperty("latest_version")
    private String latestVersion;

    private String title;

    private String description;

    @JsonProperty("update_url")
    private String updateUrl;

    @JsonProperty("force_update")
    private boolean forceUpdate;
}
