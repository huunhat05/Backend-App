package com.snaf.snaf_app.modules.appconfig.controller;

import com.snaf.snaf_app.modules.appconfig.dto.response.AnnouncementResponse;
import com.snaf.snaf_app.modules.appconfig.dto.response.AppStatusResponse;
import com.snaf.snaf_app.modules.appconfig.dto.response.UpdateConfigResponse;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.AnnouncementConfig;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.AppUpdateConfig;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.FlagsmithService;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * Endpoint trả thông tin cập nhật ứng dụng cho client.
 * Public — không cần đăng nhập (xem PUBLIC_ENDPOINTS trong SecurityConfig).
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/app")
@RequiredArgsConstructor
public class AppConfigController {

    private final FlagsmithService flagsmithService;

    /**
     * GET /api/v1/app/update-config?currentVersion=x.y.z
     *
     * Fail-safe: nếu Flagsmith không trả được config (null) → trả hasUpdate=false
     * thay vì throw exception — client không bị crash vì server không đến được Flagsmith.
     */
    @GetMapping("/update-config")
    public ResponseEntity<ApiResponse<UpdateConfigResponse>> getUpdateConfig(
            @RequestParam String currentVersion) {

        AppUpdateConfig config = flagsmithService.getValue("app_update_config", AppUpdateConfig.class);

        if (config == null || config.getLatestVersion() == null) {
            log.warn("app_update_config unavailable from Flagsmith; returning hasUpdate=false");
            UpdateConfigResponse fallback = UpdateConfigResponse.builder()
                    .hasUpdate(false)
                    .build();
            return ResponseEntity.ok(ApiResponse.<UpdateConfigResponse>builder()
                    .message("Lấy cấu hình cập nhật thành công.")
                    .result(fallback)
                    .timestamp(LocalDateTime.now())
                    .build());
        }

        boolean hasUpdate = isNewer(config.getLatestVersion(), currentVersion);

        UpdateConfigResponse result = UpdateConfigResponse.builder()
                .hasUpdate(hasUpdate)
                .forceUpdate(hasUpdate && config.isForceUpdate())
                .latestVersion(config.getLatestVersion())
                .title(config.getTitle())
                .description(config.getDescription())
                .updateUrl(config.getUpdateUrl())
                .build();

        return ResponseEntity.ok(ApiResponse.<UpdateConfigResponse>builder()
                .message("Lấy cấu hình cập nhật thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /**
     * GET /api/v1/app/announcement
     *
     * Gate = TOGGLE "Enabled" của feature "app_announcement" trên Flagsmith.
     * - Toggle OFF → trả hasAnnouncement=false (không hiển thị gì).
     * - Toggle ON → đọc getValue để lấy nội dung; nếu null (Flagsmith lỗi) → fail-safe hasAnnouncement=false.
     */
    @GetMapping("/announcement")
    public ResponseEntity<ApiResponse<AnnouncementResponse>> getAnnouncement() {

        if (!flagsmithService.isFeatureEnabled("app_announcement")) {
            AnnouncementResponse fallback = AnnouncementResponse.builder()
                    .hasAnnouncement(false)
                    .build();
            return ResponseEntity.ok(ApiResponse.<AnnouncementResponse>builder()
                    .message("Lấy thông báo thành công.")
                    .result(fallback)
                    .timestamp(LocalDateTime.now())
                    .build());
        }

        AnnouncementConfig config = flagsmithService.getValue("app_announcement", AnnouncementConfig.class);

        if (config == null) {
            log.warn("app_announcement toggle is ON but getValue returned null; returning hasAnnouncement=false");
            AnnouncementResponse fallback = AnnouncementResponse.builder()
                    .hasAnnouncement(false)
                    .build();
            return ResponseEntity.ok(ApiResponse.<AnnouncementResponse>builder()
                    .message("Lấy thông báo thành công.")
                    .result(fallback)
                    .timestamp(LocalDateTime.now())
                    .build());
        }

        AnnouncementResponse result = AnnouncementResponse.builder()
                .hasAnnouncement(true)
                .id(config.getId())
                .title(config.getTitle())
                .message(config.getMessage())
                .actionUrl(config.getActionUrl())
                .build();

        return ResponseEntity.ok(ApiResponse.<AnnouncementResponse>builder()
                .message("Lấy thông báo thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /**
     * GET /api/v1/app/status?currentVersion=x.y.z   (currentVersion optional)
     *
     * Endpoint gộp trả 3 trạng thái trong 1 lần gọi — giảm round-trip khi client khởi động:
     *   - maintenance : toggle bảo trì + message + allow_login
     *   - update      : null khi không truyền currentVersion; tính hasUpdate/forceUpdate khi có
     *   - announcement: toggle + nội dung (hasAnnouncement=false khi toggle OFF hoặc Flagsmith lỗi)
     *
     * Cache-Control: public, max-age=15 → CDN/proxy cache hấp thụ burst traffic khi app launch.
     * Spring Security CacheControlHeadersWriter KHÔNG ghi đè khi header đã được set bởi controller.
     *
     * Fail-safe: mọi lỗi Flagsmith đã được nuốt trong FlagsmithService → snapshot rỗng →
     * maintenance=false, update.hasUpdate=false, announcement.hasAnnouncement=false.
     */
    @GetMapping("/status")
    public ResponseEntity<ApiResponse<AppStatusResponse>> getAppStatus(
            @RequestParam(required = false) String currentVersion) {

        // ── Maintenance ───────────────────────────────────────────────────────────
        boolean maintenanceActive = flagsmithService.isFeatureEnabled("maintenance_mode");
        String maintenanceMessage = null;
        boolean maintenanceAllowLogin = false;
        if (maintenanceActive) {
            MaintenanceConfig mc = flagsmithService.getValue("maintenance_mode", MaintenanceConfig.class);
            maintenanceMessage = (mc != null && mc.getMessage() != null && !mc.getMessage().isBlank())
                    ? mc.getMessage()
                    : ErrorCode.MAINTENANCE.getMessage();
            maintenanceAllowLogin = mc != null && mc.isAllowLogin();
        }
        AppStatusResponse.MaintenanceStatus maintenance = AppStatusResponse.MaintenanceStatus.builder()
                .active(maintenanceActive)
                .message(maintenanceMessage)
                .allowLogin(maintenanceAllowLogin)
                .build();

        // ── Update (chỉ tính khi client cung cấp currentVersion) ─────────────────
        UpdateConfigResponse update = null;
        if (currentVersion != null) {
            AppUpdateConfig uc = flagsmithService.getValue("app_update_config", AppUpdateConfig.class);
            if (uc != null && uc.getLatestVersion() != null) {
                boolean hasUpdate = isNewer(uc.getLatestVersion(), currentVersion);
                update = UpdateConfigResponse.builder()
                        .hasUpdate(hasUpdate)
                        .forceUpdate(hasUpdate && uc.isForceUpdate())
                        .latestVersion(uc.getLatestVersion())
                        .title(uc.getTitle())
                        .description(uc.getDescription())
                        .updateUrl(uc.getUpdateUrl())
                        .build();
            } else {
                log.warn("app_update_config unavailable from Flagsmith in /status; returning hasUpdate=false");
                update = UpdateConfigResponse.builder().hasUpdate(false).build();
            }
        }

        // ── Announcement ──────────────────────────────────────────────────────────
        AnnouncementResponse announcement;
        if (!flagsmithService.isFeatureEnabled("app_announcement")) {
            announcement = AnnouncementResponse.builder().hasAnnouncement(false).build();
        } else {
            AnnouncementConfig ac = flagsmithService.getValue("app_announcement", AnnouncementConfig.class);
            if (ac == null) {
                log.warn("app_announcement toggle is ON but getValue returned null in /status; returning hasAnnouncement=false");
                announcement = AnnouncementResponse.builder().hasAnnouncement(false).build();
            } else {
                announcement = AnnouncementResponse.builder()
                        .hasAnnouncement(true)
                        .id(ac.getId())
                        .title(ac.getTitle())
                        .message(ac.getMessage())
                        .actionUrl(ac.getActionUrl())
                        .build();
            }
        }

        AppStatusResponse result = AppStatusResponse.builder()
                .maintenance(maintenance)
                .update(update)
                .announcement(announcement)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=15")
                .body(ApiResponse.<AppStatusResponse>builder()
                        .message("Lấy trạng thái ứng dụng thành công.")
                        .result(result)
                        .timestamp(LocalDateTime.now())
                        .build());
    }

    /**
     * So sánh phiên bản semantic (major.minor.patch).
     * Trả true nếu latest > current; false nếu bằng hoặc cũ hơn.
     * Xử lý số segment khác nhau bằng cách pad 0.
     * Fail-safe khi version không đúng định dạng số: trả false, log warning.
     */
    private static boolean isNewer(String latest, String current) {
        try {
            String[] latestParts = latest.split("\\.");
            String[] currentParts = current.split("\\.");
            int len = Math.max(latestParts.length, currentParts.length);

            for (int i = 0; i < len; i++) {
                int l = i < latestParts.length ? Integer.parseInt(latestParts[i].trim()) : 0;
                int c = i < currentParts.length ? Integer.parseInt(currentParts[i].trim()) : 0;
                if (l > c) return true;
                if (l < c) return false;
            }
            return false; // bằng nhau
        } catch (NumberFormatException e) {
            log.warn("Version comparison failed (latest='{}', current='{}'): {}; treating as no update",
                    latest, current, e.getMessage());
            return false;
        }
    }
}
