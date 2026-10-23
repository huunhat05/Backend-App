package com.snaf.snaf_app.modules.campaign.services.impl;

import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository.LinkTarget;
import com.snaf.snaf_app.modules.campaign.services.CampaignClickRecorder;
import com.snaf.snaf_app.modules.campaign.services.CampaignRedirectService;
import com.snaf.snaf_app.modules.campaign.util.CampaignRedirectUrls;
import com.snaf.snaf_app.modules.campaign.util.UserAgentParser;
import com.snaf.snaf_app.modules.campaign.util.VisitorHasher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Redirect link chiến dịch: 1 lookup theo code (UNIQUE index) rồi trả URL ngay; ghi click chạy async.
 * Không @Transactional — chỉ 1 câu SELECT, tránh giữ connection lâu trên endpoint public.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CampaignRedirectServiceImpl implements CampaignRedirectService {

    /** code = "{slug}-{mã ngắn}" nên chỉ gồm a-z, 0-9, '-', tối đa 60 ký tự — chặn rác trước khi chạm DB. */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final int MAX_CODE_LENGTH = 60;

    private final CampaignTrackingRepository trackingRepository;
    private final CampaignClickRecorder clickRecorder;
    private final VisitorHasher visitorHasher;

    /** Trang đích mặc định khi code lạ/đã lưu trữ — đổi bằng env LANDING_URL. */
    @Value("${app.landing-url}")
    private String landingUrl;

    @Override
    public String resolveRedirect(String code, String clientIp, String userAgent, boolean record) {
        try {
            String normalized = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
            if (normalized.isEmpty() || normalized.length() > MAX_CODE_LENGTH
                    || !CODE_PATTERN.matcher(normalized).matches()) {
                return landingUrl;
            }

            LinkTarget target = trackingRepository.findLinkByCode(normalized).orElse(null);
            if (target == null || target.archived()) {
                return landingUrl;
            }

            UUID clickId = UUID.randomUUID();
            if (record) {
                UserAgentParser.Info ua = UserAgentParser.parse(userAgent);
                clickRecorder.record(clickId, target.linkId(), visitorHasher.hash(clientIp, userAgent), ua);
            }
            return CampaignRedirectUrls.build(target.destinationUrl(), target.platform(), target.slug(), clickId);
        } catch (Exception ex) {
            // Link marketing đã phát hành không được hiện trang lỗi cho người xem — về landing.
            log.warn("Redirect campaign lỗi (code={}): {}", code, ex.getMessage());
            return landingUrl;
        }
    }
}
