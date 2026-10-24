package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Nguồn duy nhất trả lời "đang bảo trì không / message / allow_login" — bọc FlagsmithService để
 * MaintenanceFilter và AuthServiceImpl dùng chung, không lặp luật.
 *
 * Fail-safe: mọi lỗi khi đọc Flagsmith → coi như KHÔNG bảo trì (không bao giờ ném exception).
 * Toggle ON mà config null/parse lỗi → message=null (dùng mặc định của ErrorCode), allowLogin=false.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaintenanceState {

    private static final String FEATURE = "maintenance_mode";

    /** Ảnh chụp trạng thái bảo trì tại một thời điểm. */
    public record Snapshot(boolean active, boolean allowLogin, String message) {
        public static final Snapshot OFF = new Snapshot(false, false, null);
    }

    private final FlagsmithService flagsmithService;

    public Snapshot current() {
        try {
            if (!flagsmithService.isFeatureEnabled(FEATURE)) {
                return Snapshot.OFF;
            }
            MaintenanceConfig config = flagsmithService.getValue(FEATURE, MaintenanceConfig.class);
            if (config == null) {
                return new Snapshot(true, false, null);
            }
            return new Snapshot(true, config.isAllowLogin(), config.getMessage());
        } catch (Exception e) {
            log.warn("MaintenanceState: lỗi khi đọc trạng thái bảo trì, coi như không bảo trì: {}", e.getMessage());
            return Snapshot.OFF;
        }
    }
}
