package com.snaf.snaf_app.modules.campaign.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.AttributionRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import com.snaf.snaf_app.modules.campaign.repository.CampaignRepository;
import com.snaf.snaf_app.modules.campaign.repository.CampaignTrackingRepository;
import com.snaf.snaf_app.modules.campaign.services.CampaignAttributionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CampaignAttributionServiceImpl implements CampaignAttributionService {

    static final int MAX_UTM_LENGTH = 100;

    private final CampaignTrackingRepository trackingRepository;
    private final CampaignRepository campaignRepository;

    @Override
    public void apply(Account account, AttributionRequest attribution) {
        if (account == null || attribution == null) {
            return;
        }
        try {
            // utm thô: lưu bất kể có khớp chiến dịch hay không.
            account.setAcqSource(clean(attribution.getSource()));
            account.setAcqMedium(clean(attribution.getMedium()));
            account.setAcqCampaign(clean(attribution.getCampaign()));

            if (resolveByClick(account, attribution.getClickId())) {
                return;
            }
            resolveBySlugAndSource(account, attribution);
        } catch (Exception ex) {
            log.warn("Bỏ qua attribution do lỗi: {}", ex.getMessage());
        }
    }

    private boolean resolveByClick(Account account, String rawClickId) {
        UUID clickId = parseUuid(rawClickId);
        if (clickId == null) {
            return false;
        }
        Optional<CampaignTrackingRepository.ClickSource> source = trackingRepository.findClickSource(clickId);
        if (source.isEmpty()) {
            return false;
        }
        account.setAcqCampaignId(source.get().campaignId());
        account.setAcqPlatform(source.get().platform().name());
        account.setAcqClickId(clickId);
        return true;
    }

    private void resolveBySlugAndSource(Account account, AttributionRequest attribution) {
        String slug = clean(attribution.getCampaign());
        Optional<CampaignPlatform> platform = CampaignPlatform.fromUtm(attribution.getSource());
        if (slug == null || platform.isEmpty()) {
            return;
        }
        campaignRepository.findBySlug(slug.toLowerCase(Locale.ROOT)).ifPresent(campaign -> {
            account.setAcqCampaignId(campaign.getId());
            account.setAcqPlatform(platform.get().name());
        });
    }

    /** Trim, rỗng → null, cắt tối đa 100 ký tự. */
    static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim();
        if (v.isEmpty()) {
            return null;
        }
        return v.length() > MAX_UTM_LENGTH ? v.substring(0, MAX_UTM_LENGTH) : v;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank() || raw.trim().length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
