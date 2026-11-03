package com.snaf.snaf_app.modules.campaign.services.impl;

import com.snaf.snaf_app.modules.campaign.dto.request.CampaignCreateRequest;
import com.snaf.snaf_app.modules.campaign.dto.request.CampaignUpdateRequest;
import com.snaf.snaf_app.modules.campaign.dto.response.AcquisitionResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignDetailResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignSummaryResponse;
import com.snaf.snaf_app.modules.campaign.entity.Campaign;
import com.snaf.snaf_app.modules.campaign.entity.CampaignLink;
import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import com.snaf.snaf_app.modules.campaign.enums.DeviceType;
import com.snaf.snaf_app.modules.campaign.repository.AdminCampaignStatsRepository;
import com.snaf.snaf_app.modules.campaign.repository.AdminCampaignStatsRepository.BuyerStats;
import com.snaf.snaf_app.modules.campaign.repository.AdminCampaignStatsRepository.ClickStats;
import com.snaf.snaf_app.modules.campaign.repository.AdminCampaignStatsRepository.SignupStats;
import com.snaf.snaf_app.modules.campaign.repository.CampaignLinkRepository;
import com.snaf.snaf_app.modules.campaign.repository.CampaignRepository;
import com.snaf.snaf_app.modules.campaign.services.AdminCampaignService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.AdminDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminCampaignServiceImpl implements AdminCampaignService {

    private static final ClickStats NO_CLICKS = new ClickStats(0, 0, 0, 0, 0, 0, 0, 0);
    private static final SignupStats NO_SIGNUPS = new SignupStats(0, 0);
    private static final BuyerStats NO_BUYERS = new BuyerStats(0, 0);

    private final CampaignRepository campaignRepository;
    private final CampaignLinkRepository linkRepository;
    private final AdminCampaignStatsRepository statsRepository;

    /** Gốc công khai của link chiến dịch (không gồm /api/v1) để dựng link {base}/l/{code}. */
    @Value("${app.campaign-link-base-url}")
    private String campaignLinkBaseUrl;

    /** Đích mặc định của chiến dịch khi admin không nhập URL — đổi bằng env LANDING_URL. */
    @Value("${app.landing-url}")
    private String landingUrl;

    @Override
    @Transactional(readOnly = true)
    public List<CampaignSummaryResponse> list(String from, String to, boolean includeArchived) {
        AdminDateRange range = AdminDateRange.parse(from, to);
        List<Campaign> campaigns = includeArchived
                ? campaignRepository.findAllByOrderByCreatedAtDesc()
                : campaignRepository.findAllByArchivedFalseOrderByCreatedAtDesc();
        if (campaigns.isEmpty()) {
            return List.of();
        }

        Map<String, ClickStats> clicks = statsRepository.clicksByCampaign(null, range.fromUtc(), range.toUtc());
        Map<String, SignupStats> signups = statsRepository.signupsByCampaign(null, range.fromUtc(), range.toUtc());
        Map<String, BuyerStats> buyers = statsRepository.buyersByCampaign(null, range.fromVn(), range.toVn());
        Map<String, Long> returning = statsRepository.returningByCampaign(null, range.fromUtc(), range.toUtc());

        List<CampaignSummaryResponse> result = new ArrayList<>(campaigns.size());
        for (Campaign c : campaigns) {
            String key = c.getId().toString();
            ClickStats click = clicks.getOrDefault(key, NO_CLICKS);
            result.add(CampaignSummaryResponse.builder()
                    .id(c.getId())
                    .slug(c.getSlug())
                    .name(c.getName())
                    .destinationUrl(c.getDestinationUrl())
                    .note(c.getNote())
                    .archived(c.isArchived())
                    .createdAt(c.getCreatedAt())
                    .clicks(click.clicks())
                    .uniqueVisitors(click.uniqueVisitors())
                    .signups(signups.getOrDefault(key, NO_SIGNUPS).signups())
                    .returningUsers(returning.getOrDefault(key, 0L))
                    .proBuyers(buyers.getOrDefault(key, NO_BUYERS).buyers())
                    .revenue(buyers.getOrDefault(key, NO_BUYERS).revenue())
                    .build());
        }
        return result;
    }

    @Override
    @Transactional
    public CampaignDetailResponse create(CampaignCreateRequest request) {
        String slug = request.getSlug().trim();
        if (campaignRepository.existsBySlug(slug)) {
            throw new ApiException(ErrorCode.CAMPAIGN_SLUG_TAKEN);
        }

        Campaign campaign = Campaign.builder()
                .slug(slug)
                .name(request.getName().trim())
                .destinationUrl(resolveDestination(request.getDestinationUrl()))
                .note(normalizeNote(request.getNote()))
                .archived(false)
                .build();

        try {
            campaignRepository.saveAndFlush(campaign);
            List<CampaignLink> links = new ArrayList<>();
            for (CampaignPlatform platform : CampaignPlatform.values()) {
                links.add(CampaignLink.builder()
                        .campaignId(campaign.getId())
                        .platform(platform)
                        .code(slug + "-" + platform.getShortCode())
                        .build());
            }
            linkRepository.saveAllAndFlush(links);
        } catch (DataIntegrityViolationException ex) {
            // Race: request khác vừa tạo cùng slug giữa existsBySlug và insert.
            throw new ApiException(ErrorCode.CAMPAIGN_SLUG_TAKEN);
        }
        return buildDetail(campaign, AdminDateRange.parse(null, null));
    }

    @Override
    @Transactional
    public CampaignDetailResponse update(UUID id, CampaignUpdateRequest request) {
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.CAMPAIGN_NOT_FOUND));

        campaign.setName(request.getName().trim());
        campaign.setDestinationUrl(resolveDestination(request.getDestinationUrl()));
        campaign.setNote(normalizeNote(request.getNote()));
        if (request.getArchived() != null) {
            campaign.setArchived(request.getArchived());
        }
        campaignRepository.save(campaign);
        return buildDetail(campaign, AdminDateRange.parse(null, null));
    }

    @Override
    @Transactional(readOnly = true)
    public CampaignDetailResponse getDetail(UUID id, String from, String to) {
        AdminDateRange range = AdminDateRange.parse(from, to);
        Campaign campaign = campaignRepository.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.CAMPAIGN_NOT_FOUND));
        return buildDetail(campaign, range);
    }

    @Override
    @Transactional(readOnly = true)
    public AcquisitionResponse acquisition(String from, String to) {
        AdminDateRange range = AdminDateRange.parse(from, to);
        Map<String, Long> signups = statsRepository.signupsBySource(range.fromUtc(), range.toUtc());
        Map<String, Long> buyers = statsRepository.buyersBySource(range.fromVn(), range.toVn());

        Set<String> sources = new LinkedHashSet<>(signups.keySet());
        sources.addAll(buyers.keySet());

        List<AcquisitionResponse.SourceItem> items = new ArrayList<>();
        for (String source : sources) {
            items.add(AcquisitionResponse.SourceItem.builder()
                    .source(source)
                    .signups(signups.getOrDefault(source, 0L))
                    .proBuyers(buyers.getOrDefault(source, 0L))
                    .build());
        }
        items.sort((a, b) -> Long.compare(b.getSignups(), a.getSignups()));
        return AcquisitionResponse.builder().bySource(items).build();
    }

    // ── helpers ────────────────────────────────────────────────

    private CampaignDetailResponse buildDetail(Campaign campaign, AdminDateRange range) {
        UUID cid = campaign.getId();
        Map<String, ClickStats> clicks = statsRepository.clicksByPlatform(cid, range.fromUtc(), range.toUtc());
        Map<String, SignupStats> signups = statsRepository.signupsByPlatform(cid, range.fromUtc(), range.toUtc());
        Map<String, BuyerStats> buyers = statsRepository.buyersByPlatform(cid, range.fromVn(), range.toVn());
        Map<String, Long> returning = statsRepository.returningByPlatform(cid, range.fromUtc(), range.toUtc());
        long uniqueVisitors = statsRepository.uniqueVisitors(cid, range.fromUtc(), range.toUtc());

        Map<CampaignPlatform, String> codes = new LinkedHashMap<>();
        for (CampaignLink link : linkRepository.findByCampaignId(cid)) {
            codes.put(link.getPlatform(), link.getCode());
        }

        List<CampaignDetailResponse.PlatformItem> platforms = new ArrayList<>();
        long totalClicks = 0, botClicks = 0, totalSignups = 0, totalReturning = 0, verified = 0, proBuyers = 0, revenue = 0;
        for (CampaignPlatform platform : CampaignPlatform.values()) {
            String key = platform.name();
            ClickStats click = clicks.getOrDefault(key, NO_CLICKS);
            SignupStats signup = signups.getOrDefault(key, NO_SIGNUPS);
            BuyerStats buyer = buyers.getOrDefault(key, NO_BUYERS);
            String code = codes.get(platform);

            Map<String, Long> devices = new LinkedHashMap<>();
            devices.put(DeviceType.ANDROID.name(), click.android());
            devices.put(DeviceType.IOS.name(), click.ios());
            devices.put(DeviceType.DESKTOP.name(), click.desktop());
            devices.put(DeviceType.OTHER.name(), click.other());

            platforms.add(CampaignDetailResponse.PlatformItem.builder()
                    .platform(key)
                    .code(code)
                    .url(code == null ? null : trimTrailingSlash(campaignLinkBaseUrl) + "/l/" + code)
                    .clicks(click.clicks())
                    .uniqueVisitors(click.uniqueVisitors())
                    .signups(signup.signups())
                    .returningUsers(returning.getOrDefault(key, 0L))
                    .proBuyers(buyer.buyers())
                    .revenue(buyer.revenue())
                    .devices(devices)
                    .inAppClicks(click.inApp())
                    .build());

            totalClicks += click.clicks();
            botClicks += click.botClicks();
            totalSignups += signup.signups();
            totalReturning += returning.getOrDefault(key, 0L);
            verified += signup.verified();
            proBuyers += buyer.buyers();
            revenue += buyer.revenue();
        }

        // Theo ngày (lịch VN): chỉ ngày có click, mỗi ngày đủ 7 nền tảng.
        Map<java.time.LocalDate, Map<String, Long>> byDay = new TreeMap<>();
        for (AdminCampaignStatsRepository.DailyClicks d
                : statsRepository.dailyClicks(cid, range.fromUtc(), range.toUtc())) {
            byDay.computeIfAbsent(d.date(), k -> emptyPlatformMap()).put(d.platform(), d.clicks());
        }
        List<CampaignDetailResponse.DailyItem> daily = new ArrayList<>();
        byDay.forEach((date, map) -> daily.add(
                CampaignDetailResponse.DailyItem.builder().date(date).byPlatform(map).build()));

        return CampaignDetailResponse.builder()
                .id(cid)
                .slug(campaign.getSlug())
                .name(campaign.getName())
                .destinationUrl(campaign.getDestinationUrl())
                .note(campaign.getNote())
                .archived(campaign.isArchived())
                .createdAt(campaign.getCreatedAt())
                .from(range.from())
                .to(range.to())
                .totals(CampaignDetailResponse.Totals.builder()
                        .clicks(totalClicks)
                        .uniqueVisitors(uniqueVisitors)
                        .botClicks(botClicks)
                        .signups(totalSignups)
                        .verifiedSignups(verified)
                        .returningUsers(totalReturning)
                        .proBuyers(proBuyers)
                        .revenue(revenue)
                        .build())
                .platforms(platforms)
                .daily(daily)
                .build();
    }

    private static Map<String, Long> emptyPlatformMap() {
        Map<String, Long> map = new LinkedHashMap<>();
        for (CampaignPlatform p : CampaignPlatform.values()) {
            map.put(p.name(), 0L);
        }
        return map;
    }

    /** URL đích: bỏ trống → landing; phải là http/https hợp lệ, có host. */
    private String resolveDestination(String raw) {
        String url = raw == null || raw.isBlank() ? landingUrl : raw.trim();
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "URL đích không hợp lệ (phải là http/https)");
        }
        return url;
    }

    private static String normalizeNote(String note) {
        return note == null || note.isBlank() ? null : note.trim();
    }

    private static String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
