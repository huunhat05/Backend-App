package com.snaf.snaf_app.modules.appconfig.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Response gộp của GET /api/v1/app/status — trả 3 trạng thái trong 1 lần gọi
 * để client không phải bắn 3 request riêng khi khởi động.
 *
 * - maintenance : toggle bảo trì + message + allow_login
 * - update      : null khi không truyền currentVersion; populated khi có param
 * - announcement: thông báo in-app (hasAnnouncement=false khi toggle OFF hoặc Flagsmith lỗi)
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AppStatusResponse {

    private MaintenanceStatus maintenance;

    /** null khi request không cung cấp currentVersion */
    private UpdateConfigResponse update;

    private AnnouncementResponse announcement;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class MaintenanceStatus {

        /** true khi toggle "maintenance_mode" bật trên Flagsmith */
        private boolean active;

        /** Message hiển thị cho user khi bảo trì; null khi active=false */
        private String message;

        /** Liệu trang login có được phép truy cập trong bảo trì không */
        private boolean allowLogin;
    }
}
