package com.snaf.snaf_app.modules.campaign.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Thống kê chiến dịch cho admin — JDBC thuần, cùng quy ước mốc giờ với AdminStatsRepository:
 *  - *Utc : giờ UTC naive — so với campaign_clicks.clicked_at và accounts.created_at;
 *  - *Vn  : giờ VN naive — so với payment_orders.paid_at (đơn PAID giống thống kê doanh thu).
 * Mọi cận trên đều LOẠI TRỪ. campaignId = null nghĩa là gộp theo MỌI chiến dịch.
 */
@Repository
@RequiredArgsConstructor
public class AdminCampaignStatsRepository {

    private static final String VN_DAY = "(k.clicked_at AT TIME ZONE 'UTC' AT TIME ZONE 'Asia/Ho_Chi_Minh')::date";

    private final NamedParameterJdbcTemplate jdbc;

    public record ClickStats(long clicks, long uniqueVisitors, long botClicks,
                             long android, long ios, long desktop, long other, long inApp) {
    }

    public record SignupStats(long signups, long verified) {
    }

    public record BuyerStats(long buyers, long revenue) {
    }

    // ── Lượt bấm ────────────────────────────────────────────────

    /** campaign_id (chuỗi UUID) → số liệu click; chỉ có chiến dịch có click trong kỳ. */
    public Map<String, ClickStats> clicksByCampaign(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return clicks("l.campaign_id", campaignId, fromUtc, toUtc);
    }

    /** platform (tên enum) → số liệu click của 1 chiến dịch. */
    public Map<String, ClickStats> clicksByPlatform(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return clicks("l.platform", campaignId, fromUtc, toUtc);
    }

    private Map<String, ClickStats> clicks(String groupCol, UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        Map<String, ClickStats> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS grp,
                       COUNT(*) FILTER (WHERE k.counted) AS clicks,
                       COUNT(DISTINCT k.visitor_hash) FILTER (WHERE k.counted) AS uniq,
                       COUNT(*) FILTER (WHERE k.is_bot) AS bots,
                       COUNT(*) FILTER (WHERE k.counted AND k.device = 'ANDROID') AS android,
                       COUNT(*) FILTER (WHERE k.counted AND k.device = 'IOS') AS ios,
                       COUNT(*) FILTER (WHERE k.counted AND k.device = 'DESKTOP') AS desktop,
                       COUNT(*) FILTER (WHERE k.counted AND k.device = 'OTHER') AS other,
                       COUNT(*) FILTER (WHERE k.counted AND k.in_app) AS in_app
                FROM campaign_clicks k JOIN campaign_links l ON l.id = k.link_id
                WHERE k.clicked_at >= :from AND k.clicked_at < :to %s
                GROUP BY grp
                """.formatted(groupCol, campaignId == null ? "" : "AND l.campaign_id = :cid"),
                params(campaignId, fromUtc, toUtc),
                rs -> {
                    result.put(rs.getString("grp"), new ClickStats(
                            rs.getLong("clicks"), rs.getLong("uniq"), rs.getLong("bots"),
                            rs.getLong("android"), rs.getLong("ios"), rs.getLong("desktop"),
                            rs.getLong("other"), rs.getLong("in_app")));
                });
        return result;
    }

    /** Số visitor khác nhau (trong các click được đếm) của riêng 1 chiến dịch — không cộng dồn theo nền tảng. */
    public long uniqueVisitors(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        Long v = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT k.visitor_hash)
                FROM campaign_clicks k JOIN campaign_links l ON l.id = k.link_id
                WHERE l.campaign_id = :cid AND k.counted AND k.clicked_at >= :from AND k.clicked_at < :to
                """, params(campaignId, fromUtc, toUtc), Long.class);
        return v == null ? 0 : v;
    }

    public record DailyClicks(LocalDate date, String platform, long clicks) {
    }

    /** Lượt bấm được đếm theo ngày (lịch VN) và nền tảng; chỉ trả ngày có dữ liệu. */
    public List<DailyClicks> dailyClicks(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return jdbc.query("""
                SELECT %s AS d, l.platform, COUNT(*) AS c
                FROM campaign_clicks k JOIN campaign_links l ON l.id = k.link_id
                WHERE l.campaign_id = :cid AND k.counted AND k.clicked_at >= :from AND k.clicked_at < :to
                GROUP BY d, l.platform ORDER BY d
                """.formatted(VN_DAY), params(campaignId, fromUtc, toUtc),
                (rs, i) -> new DailyClicks(rs.getDate("d").toLocalDate(), rs.getString("platform"), rs.getLong("c")));
    }

    // ── Đăng ký (accounts.created_at — UTC) ─────────────────────

    public Map<String, SignupStats> signupsByCampaign(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return signups("acq_campaign_id", campaignId, fromUtc, toUtc);
    }

    public Map<String, SignupStats> signupsByPlatform(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return signups("acq_platform", campaignId, fromUtc, toUtc);
    }

    private Map<String, SignupStats> signups(String groupCol, UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        Map<String, SignupStats> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS grp, COUNT(*) AS signups, COUNT(*) FILTER (WHERE status <> 'UNVERIFIED') AS verified
                FROM accounts
                WHERE acq_campaign_id IS NOT NULL AND NOT acq_via_login AND created_at >= :from AND created_at < :to %s
                GROUP BY grp
                """.formatted(groupCol, campaignId == null ? "" : "AND acq_campaign_id = :cid"),
                params(campaignId, fromUtc, toUtc),
                rs -> {
                    if (rs.getString("grp") != null) {
                        result.put(rs.getString("grp"), new SignupStats(rs.getLong("signups"), rs.getLong("verified")));
                    }
                });
        return result;
    }

    // ── Returning users: account cũ được gán chiến dịch lúc đăng nhập (acq_attributed_at — UTC) ──

    public Map<String, Long> returningByCampaign(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return returning("acq_campaign_id", campaignId, fromUtc, toUtc);
    }

    public Map<String, Long> returningByPlatform(UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        return returning("acq_platform", campaignId, fromUtc, toUtc);
    }

    private Map<String, Long> returning(String groupCol, UUID campaignId, LocalDateTime fromUtc, LocalDateTime toUtc) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS grp, COUNT(*) AS c
                FROM accounts
                WHERE acq_campaign_id IS NOT NULL AND acq_via_login
                  AND acq_attributed_at >= :from AND acq_attributed_at < :to %s
                GROUP BY grp
                """.formatted(groupCol, campaignId == null ? "" : "AND acq_campaign_id = :cid"),
                params(campaignId, fromUtc, toUtc),
                rs -> {
                    if (rs.getString("grp") != null) {
                        result.put(rs.getString("grp"), rs.getLong("c"));
                    }
                });
        return result;
    }

    // ── Mua Pro (payment_orders.paid_at — giờ VN) ───────────────

    public Map<String, BuyerStats> buyersByCampaign(UUID campaignId, LocalDateTime fromVn, LocalDateTime toVn) {
        return buyers("a.acq_campaign_id", campaignId, fromVn, toVn);
    }

    public Map<String, BuyerStats> buyersByPlatform(UUID campaignId, LocalDateTime fromVn, LocalDateTime toVn) {
        return buyers("a.acq_platform", campaignId, fromVn, toVn);
    }

    /** Account thuộc chiến dịch (bất kể đăng ký lúc nào) có đơn PAID trong kỳ: số account khác nhau + tổng amount. */
    private Map<String, BuyerStats> buyers(String groupCol, UUID campaignId, LocalDateTime fromVn, LocalDateTime toVn) {
        Map<String, BuyerStats> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS grp, COUNT(DISTINCT a.id) AS buyers, COALESCE(SUM(o.amount), 0) AS revenue
                FROM payment_orders o JOIN accounts a ON a.id = o.account_id
                WHERE o.status = 'PAID' AND o.paid_at >= :from AND o.paid_at < :to
                  AND a.acq_campaign_id IS NOT NULL %s
                GROUP BY grp
                """.formatted(groupCol, campaignId == null ? "" : "AND a.acq_campaign_id = :cid"),
                params(campaignId, fromVn, toVn),
                rs -> {
                    if (rs.getString("grp") != null) {
                        result.put(rs.getString("grp"), new BuyerStats(rs.getLong("buyers"), rs.getLong("revenue")));
                    }
                });
        return result;
    }

    // ── Nguồn đăng ký theo utm_source thô (kể cả organic) ──────

    private static final String SOURCE_EXPR = "COALESCE(NULLIF(LOWER(BTRIM(%s)), ''), 'organic')";
    private static final int MAX_SOURCES = 100;

    public Map<String, Long> signupsBySource(LocalDateTime fromUtc, LocalDateTime toUtc) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS src, COUNT(*) AS c
                FROM accounts
                WHERE NOT acq_via_login AND created_at >= :from AND created_at < :to
                GROUP BY src ORDER BY c DESC, src LIMIT %d
                """.formatted(SOURCE_EXPR.formatted("acq_source"), MAX_SOURCES),
                params(null, fromUtc, toUtc),
                rs -> {
                    result.put(rs.getString("src"), rs.getLong("c"));
                });
        return result;
    }

    /** Account (theo nguồn của chính nó) có đơn PAID trong kỳ. */
    public Map<String, Long> buyersBySource(LocalDateTime fromVn, LocalDateTime toVn) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT %s AS src, COUNT(DISTINCT a.id) AS c
                FROM payment_orders o JOIN accounts a ON a.id = o.account_id
                WHERE o.status = 'PAID' AND o.paid_at >= :from AND o.paid_at < :to
                GROUP BY src ORDER BY c DESC, src LIMIT %d
                """.formatted(SOURCE_EXPR.formatted("a.acq_source"), MAX_SOURCES),
                params(null, fromVn, toVn),
                rs -> {
                    result.put(rs.getString("src"), rs.getLong("c"));
                });
        return result;
    }

    private static MapSqlParameterSource params(UUID campaignId, LocalDateTime from, LocalDateTime to) {
        MapSqlParameterSource p = new MapSqlParameterSource("from", from).addValue("to", to);
        if (campaignId != null) {
            p.addValue("cid", campaignId);
        }
        return p;
    }
}
