package com.snaf.snaf_app.modules.campaign.services;

import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.util.CampaignClickPolicy;
import com.snaf.snaf_app.modules.campaign.util.UserAgentParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Ghi lượt bấm link NGOÀI request (@Async) để redirect trả 302 ngay, không chờ DB.
 * Lỗi ghi (DB chậm, pool đầy, ...) chỉ log — không bao giờ ảnh hưởng người bấm link.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CampaignClickRecorder {

    private final CampaignTrackingRepository trackingRepository;

    @Async
    public void record(UUID clickId, UUID linkId, String visitorHash, UserAgentParser.Info ua) {
        try {
            // clicked_at là giờ UTC naive (khớp BaseEntity.createdAt); dedupe cũng tính theo mốc này.
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            LocalDateTime lastCounted = ua.bot() ? null
                    : trackingRepository.findLastCountedClickAt(
                            linkId, visitorHash, now.minus(CampaignClickPolicy.DEDUPE_WINDOW)).orElse(null);
            boolean counted = CampaignClickPolicy.isCounted(ua.bot(), lastCounted, now);
            trackingRepository.insertClick(clickId, linkId, now, visitorHash, ua.device(), ua.inApp(), ua.bot(), counted);
        } catch (Exception ex) {
            log.warn("Không ghi được lượt bấm link campaign (link={}): {}", linkId, ex.getMessage());
        }
    }
}
