package com.snaf.snaf_app.modules.appconfig.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Response trả về cho client từ GET /api/v1/app/announcement.
 * Không expose trực tiếp trường is_active từ Flagsmith;
 * thay bằng hasAnnouncement để client không cần biết nguồn dữ liệu.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AnnouncementResponse {

    private boolean hasAnnouncement;
    private String id;
    private String title;
    private String message;
    private String actionUrl;
}
