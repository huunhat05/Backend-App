package com.snaf.snaf_app.modules.appconfig.dto.response;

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
public class UpdateConfigResponse {

    private boolean hasUpdate;
    private boolean forceUpdate;
    private String latestVersion;
    private String title;
    private String description;
    private String updateUrl;
}
