package com.snaf.snaf_app.modules.campaign.repository;

import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import com.snaf.snaf_app.modules.campaign.enums.DeviceType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Đường nóng của redirect /l/{code} và gán nguồn đăng ký: toàn JDBC thuần, mỗi thao tác 1 câu lệnh
 * trúng index (code UNIQUE, (link_id, visitor_hash, clicked_at), PK click).
 */
@Repository
@RequiredArgsConstructor
public class CampaignTrackingRepository {

    private final NamedParameterJdbcTemplate jdbc;

    /** Link + thông tin chiến dịch cần để redirect. */
    public record LinkTarget(UUID linkId, UUID campaignId, CampaignPlatform platform, String slug,
                             String destinationUrl, boolean archived) {
    }

    public Optional<LinkTarget> findLinkByCode(String code) {
        List<LinkTarget> rows = jdbc.query("""
                SELECT l.id, l.campaign_id, l.platform, c.slug, c.destination_url, c.archived
                FROM campaign_links l JOIN campaigns c ON c.id = l.campaign_id
                WHERE l.code = :code
                """, new MapSqlParameterSource("code", code),
                (rs, i) -> new LinkTarget(
                        rs.getObject("id", UUID.class),
                        rs.getObject("campaign_id", UUID.class),
                        CampaignPlatform.valueOf(rs.getString("platform")),
                        rs.getString("slug"),
                        rs.getString("destination_url"),
                        rs.getBoolean("archived")));
        return rows.stream().findFirst();
    }

    /** Lần bấm ĐƯỢC ĐẾM gần nhất của cùng visitor trên cùng link kể từ `since` (empty nếu không có). */
    public Optional<LocalDateTime> findLastCountedClickAt(UUID linkId, String visitorHash, LocalDateTime since) {
        List<LocalDateTime> rows = jdbc.query("""
                SELECT MAX(clicked_at) AS last_at FROM campaign_clicks
                WHERE link_id = :link AND visitor_hash = :hash AND counted AND clicked_at > :since
                """, new MapSqlParameterSource("link", linkId).addValue("hash", visitorHash).addValue("since", since),
                (rs, i) -> rs.getObject("last_at", LocalDateTime.class));
        return rows.stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public void insertClick(UUID clickId, UUID linkId, LocalDateTime clickedAtUtc, String visitorHash,
                            DeviceType device, boolean inApp, boolean bot, boolean counted) {
        jdbc.update("""
                INSERT INTO campaign_clicks (id, link_id, clicked_at, visitor_hash, device, in_app, is_bot, counted)
                VALUES (:id, :link, :at, :hash, :device, :inApp, :bot, :counted)
                """, new MapSqlParameterSource("id", clickId)
                .addValue("link", linkId)
                .addValue("at", clickedAtUtc)
                .addValue("hash", visitorHash)
                .addValue("device", device.name())
                .addValue("inApp", inApp)
                .addValue("bot", bot)
                .addValue("counted", counted));
    }

    /** Nguồn của 1 click: chiến dịch + nền tảng của link đã bấm. */
    public record ClickSource(UUID campaignId, CampaignPlatform platform) {
    }

    public Optional<ClickSource> findClickSource(UUID clickId) {
        List<ClickSource> rows = jdbc.query("""
                SELECT l.campaign_id, l.platform
                FROM campaign_clicks k JOIN campaign_links l ON l.id = k.link_id
                WHERE k.id = :id
                """, new MapSqlParameterSource("id", clickId),
                (rs, i) -> new ClickSource(rs.getObject("campaign_id", UUID.class),
                        CampaignPlatform.valueOf(rs.getString("platform"))));
        return rows.stream().findFirst();
    }
}
