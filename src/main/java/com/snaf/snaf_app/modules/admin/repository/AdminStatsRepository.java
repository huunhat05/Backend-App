package com.snaf.snaf_app.modules.admin.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Query thống kê cho admin dashboard — đọc chéo nhiều bảng nên dùng JDBC thay vì JPA repository.
 *
 * Quy ước mốc giờ (xem AdminDateRange):
 *  - tham số *Vn  : giờ VN naive — so với paid_at, expires_at, starts_at, transaction_date;
 *  - tham số *Utc : giờ UTC naive — so với created_at (BaseEntity, container chạy UTC).
 * Mọi cận trên đều LOẠI TRỪ.
 */
@Repository
@RequiredArgsConstructor
public class AdminStatsRepository {

    /** Có hoạt động = ghi bữa ăn/món, ghi cân nặng, dùng AI phân tích ảnh, chat AI Coach. */
    private static final String ACTIVITY_CTE = """
            WITH act AS (
                SELECT account_id, created_at FROM meals
                UNION ALL
                SELECT m.account_id, i.created_at FROM meal_items i JOIN meals m ON m.id = i.meal_id
                UNION ALL
                SELECT account_id, created_at FROM weight_logs
                UNION ALL
                SELECT account_id, created_at FROM ai_usage_logs
                UNION ALL
                SELECT account_id, created_at FROM coach_messages
            )
            """;

    /** Hạn Pro xa nhất (chưa thu hồi) của từng account. */
    private static final String COVERAGE_CTE = """
            WITH cov AS (
                SELECT account_id, MAX(expires_at) AS ends_at
                FROM subscriptions WHERE revoked_at IS NULL
                GROUP BY account_id
            ), payers AS (
                SELECT account_id, MAX(paid_at) AS last_paid_at
                FROM payment_orders WHERE status = 'PAID'
                GROUP BY account_id
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    // ── Doanh thu (payment_orders.paid_at — giờ VN) ─────────────

    public record RevenueTotals(long orders, long revenue, long payers) {
    }

    public RevenueTotals revenueTotals(LocalDateTime fromVn, LocalDateTime toVn) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS orders, COALESCE(SUM(amount), 0) AS revenue, COUNT(DISTINCT account_id) AS payers
                FROM payment_orders
                WHERE status = 'PAID' AND paid_at >= :from AND paid_at < :to
                """, range(fromVn, toVn),
                (rs, i) -> new RevenueTotals(rs.getLong("orders"), rs.getLong("revenue"), rs.getLong("payers")));
    }

    public record CycleRevenue(String cycle, long orders, long revenue) {
    }

    public List<CycleRevenue> revenueByCycle(LocalDateTime fromVn, LocalDateTime toVn) {
        return jdbc.query("""
                SELECT cycle, COUNT(*) AS orders, COALESCE(SUM(amount), 0) AS revenue
                FROM payment_orders
                WHERE status = 'PAID' AND paid_at >= :from AND paid_at < :to
                GROUP BY cycle ORDER BY cycle
                """, range(fromVn, toVn),
                (rs, i) -> new CycleRevenue(rs.getString("cycle"), rs.getLong("orders"), rs.getLong("revenue")));
    }

    public record DailyRevenue(LocalDate date, long orders, long revenue) {
    }

    public List<DailyRevenue> revenueDaily(LocalDateTime fromVn, LocalDateTime toVn) {
        return jdbc.query("""
                SELECT paid_at::date AS d, COUNT(*) AS orders, COALESCE(SUM(amount), 0) AS revenue
                FROM payment_orders
                WHERE status = 'PAID' AND paid_at >= :from AND paid_at < :to
                GROUP BY d ORDER BY d
                """, range(fromVn, toVn),
                (rs, i) -> new DailyRevenue(rs.getDate("d").toLocalDate(), rs.getLong("orders"), rs.getLong("revenue")));
    }

    /** newPayers: account có đơn PAID ĐẦU TIÊN trong kỳ; renewals: đơn PAID trong kỳ không phải lần đầu. */
    public record PayerKinds(long newPayers, long renewals) {
    }

    public PayerKinds payerKinds(LocalDateTime fromVn, LocalDateTime toVn) {
        return jdbc.queryForObject("""
                WITH p AS (
                    SELECT paid_at, ROW_NUMBER() OVER (PARTITION BY account_id ORDER BY paid_at, id) AS rn
                    FROM payment_orders WHERE status = 'PAID'
                )
                SELECT COUNT(*) FILTER (WHERE rn = 1) AS new_payers, COUNT(*) FILTER (WHERE rn > 1) AS renewals
                FROM p WHERE paid_at >= :from AND paid_at < :to
                """, range(fromVn, toVn),
                (rs, i) -> new PayerKinds(rs.getLong("new_payers"), rs.getLong("renewals")));
    }

    /**
     * received: tiền vào đúng tài khoản theo ngày giao dịch (giờ VN; thiếu transaction_date thì lấy
     * created_at + 7h), kể cả chưa khớp đơn — trừ giao dịch admin đánh dấu DISMISSED (không liên quan app).
     * Riêng OVERPAID bị DISMISSED (admin giữ phần dư, không hoàn) vẫn tính đủ vì tiền đơn đã là doanh thu.
     * refunded: tiền admin đã hoàn, theo ngày ghi nhận hoàn (resolved_at, giờ VN).
     */
    public record CashTotals(long received, long refunded) {
    }

    public CashTotals cash(LocalDateTime fromVn, LocalDateTime toVn) {
        return jdbc.queryForObject("""
                SELECT
                    (SELECT COALESCE(SUM(amount), 0) FROM payment_transactions
                     WHERE status <> 'IGNORED'
                       AND (resolution IS DISTINCT FROM 'DISMISSED' OR status = 'OVERPAID')
                       AND COALESCE(transaction_date, created_at + INTERVAL '7 hours') >= :from
                       AND COALESCE(transaction_date, created_at + INTERVAL '7 hours') < :to) AS received,
                    (SELECT COALESCE(SUM(refunded_amount), 0) FROM payment_transactions
                     WHERE resolution = 'REFUNDED' AND resolved_at >= :from AND resolved_at < :to) AS refunded
                """, range(fromVn, toVn),
                (rs, i) -> new CashTotals(rs.getLong("received"), rs.getLong("refunded")));
    }

    /**
     * Số đơn tạo trong kỳ theo trạng thái. Đơn PENDING đã quá hạn (chưa bị lazy-expire) tính là
     * EXPIRED để tỷ lệ chuyển đổi không bị lệch.
     */
    public Map<String, Long> ordersByStatus(LocalDateTime fromUtc, LocalDateTime toUtc, LocalDateTime nowVn) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("""
                SELECT CASE WHEN status = 'PENDING' AND expires_at <= :now THEN 'EXPIRED' ELSE status END AS s,
                       COUNT(*) AS c
                FROM payment_orders
                WHERE created_at >= :from AND created_at < :to
                GROUP BY s
                """, range(fromUtc, toUtc).addValue("now", nowVn),
                rs -> {
                    result.put(rs.getString("s"), rs.getLong("c"));
                });
        return result;
    }

    /** Đơn PENDING còn hạn ngay lúc này. */
    public long pendingOrdersNow(LocalDateTime nowVn) {
        return count("SELECT COUNT(*) FROM payment_orders WHERE status = 'PENDING' AND expires_at > :now",
                new MapSqlParameterSource("now", nowVn));
    }

    // ── Người dùng trả tiền (subscriptions — giờ VN) ────────────

    public long activePro(LocalDateTime nowVn) {
        return count("""
                SELECT COUNT(DISTINCT account_id) FROM subscriptions
                WHERE revoked_at IS NULL AND starts_at <= :now AND expires_at > :now
                """, new MapSqlParameterSource("now", nowVn));
    }

    /** Đang Pro VÀ từng có đơn PAID (khác Pro được admin tặng). */
    public long activePaying(LocalDateTime nowVn) {
        return count("""
                SELECT COUNT(DISTINCT s.account_id) FROM subscriptions s
                WHERE s.revoked_at IS NULL AND s.starts_at <= :now AND s.expires_at > :now
                  AND EXISTS (SELECT 1 FROM payment_orders o WHERE o.account_id = s.account_id AND o.status = 'PAID')
                """, new MapSqlParameterSource("now", nowVn));
    }

    public long everPaid() {
        return count("SELECT COUNT(DISTINCT account_id) FROM payment_orders WHERE status = 'PAID'",
                new MapSqlParameterSource());
    }

    /** Account từng trả tiền có hạn Pro cuối cùng rơi vào [from, min(to, now)) — hết hạn không gia hạn. */
    public long churned(LocalDateTime fromVn, LocalDateTime toVn, LocalDateTime nowVn) {
        LocalDateTime upper = toVn.isBefore(nowVn) ? toVn : nowVn;
        if (!upper.isAfter(fromVn)) {
            return 0;
        }
        return count(COVERAGE_CTE + """
                SELECT COUNT(*) FROM cov JOIN payers p ON p.account_id = cov.account_id
                WHERE cov.ends_at >= :from AND cov.ends_at < :to
                """, range(fromVn, upper));
    }

    public record ExpiringRow(UUID accountId, String email, String fullName, LocalDateTime endsAt,
                              LocalDateTime lastPaidAt) {
    }

    /** Account còn Pro, hạn cuối trong (now, until] — sắp hết hạn, sớm nhất trước. */
    public List<ExpiringRow> expiring(LocalDateTime nowVn, LocalDateTime untilVn, int limit, long offset) {
        return jdbc.query(COVERAGE_CTE + """
                SELECT a.id, a.email, a.full_name, cov.ends_at, p.last_paid_at
                FROM cov
                JOIN accounts a ON a.id = cov.account_id
                LEFT JOIN payers p ON p.account_id = cov.account_id
                WHERE cov.ends_at > :now AND cov.ends_at <= :until
                ORDER BY cov.ends_at, a.id
                LIMIT :limit OFFSET :offset
                """, new MapSqlParameterSource("now", nowVn).addValue("until", untilVn)
                        .addValue("limit", limit).addValue("offset", offset),
                (rs, i) -> new ExpiringRow(rs.getObject("id", UUID.class), rs.getString("email"),
                        rs.getString("full_name"), rs.getObject("ends_at", LocalDateTime.class),
                        rs.getObject("last_paid_at", LocalDateTime.class)));
    }

    public long countExpiring(LocalDateTime nowVn, LocalDateTime untilVn) {
        return count(COVERAGE_CTE + "SELECT COUNT(*) FROM cov WHERE cov.ends_at > :now AND cov.ends_at <= :until",
                new MapSqlParameterSource("now", nowVn).addValue("until", untilVn));
    }

    // ── Tăng trưởng user (accounts.created_at — giờ UTC) ────────

    public Map<String, Long> accountsByStatus() {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query("SELECT status, COUNT(*) AS c FROM accounts GROUP BY status ORDER BY status",
                new MapSqlParameterSource(), rs -> {
                    result.put(rs.getString("status"), rs.getLong("c"));
                });
        return result;
    }

    /** Account đã kích hoạt (không tính UNVERIFIED — đăng ký bỏ dở) có liên kết Google. */
    public long googleAccounts() {
        return count("SELECT COUNT(*) FROM accounts WHERE status <> 'UNVERIFIED' AND google_id IS NOT NULL",
                new MapSqlParameterSource());
    }

    /** User mới đã kích hoạt, tạo trong kỳ. */
    public long newUsers(LocalDateTime fromUtc, LocalDateTime toUtc) {
        return count("""
                SELECT COUNT(*) FROM accounts
                WHERE status <> 'UNVERIFIED' AND created_at >= :from AND created_at < :to
                """, range(fromUtc, toUtc));
    }

    /** Số account có hoạt động kể từ `sinceUtc` (DAU/WAU/MAU). */
    public long activeUsersSince(LocalDateTime sinceUtc) {
        return count(ACTIVITY_CTE + "SELECT COUNT(DISTINCT account_id) FROM act WHERE created_at >= :since",
                new MapSqlParameterSource("since", sinceUtc));
    }

    public record DailyUsers(LocalDate date, long newUsers, long activeUsers) {
    }

    /** Theo ngày (lịch VN): user mới đã kích hoạt + user có hoạt động. Chỉ trả ngày có số liệu. */
    public List<DailyUsers> usersDaily(LocalDateTime fromUtc, LocalDateTime toUtc) {
        return jdbc.query(ACTIVITY_CTE + """
                , active AS (
                    SELECT (created_at AT TIME ZONE 'UTC' AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS d,
                           COUNT(DISTINCT account_id) AS c
                    FROM act WHERE created_at >= :from AND created_at < :to
                    GROUP BY d
                ), signups AS (
                    SELECT (created_at AT TIME ZONE 'UTC' AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS d, COUNT(*) AS c
                    FROM accounts
                    WHERE status <> 'UNVERIFIED' AND created_at >= :from AND created_at < :to
                    GROUP BY d
                )
                SELECT COALESCE(a.d, s.d) AS d, COALESCE(s.c, 0) AS new_users, COALESCE(a.c, 0) AS active_users
                FROM active a FULL OUTER JOIN signups s ON s.d = a.d
                ORDER BY d
                """, range(fromUtc, toUtc),
                (rs, i) -> new DailyUsers(rs.getDate("d").toLocalDate(), rs.getLong("new_users"),
                        rs.getLong("active_users")));
    }

    // ── Theo từng account (danh sách /admin/users) ──────────────

    /** account → hạn Pro xa nhất nếu ĐANG Pro lúc nowVn (account FREE không có trong map). */
    public Map<UUID, LocalDateTime> proEndsByAccount(Collection<UUID> accountIds, LocalDateTime nowVn) {
        Map<UUID, LocalDateTime> result = new HashMap<>();
        if (accountIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT account_id, MAX(expires_at) AS ends_at FROM subscriptions
                WHERE account_id IN (:ids) AND revoked_at IS NULL AND expires_at > :now
                GROUP BY account_id
                HAVING MIN(starts_at) <= :now
                """, new MapSqlParameterSource("ids", accountIds).addValue("now", nowVn),
                rs -> {
                    result.put(rs.getObject("account_id", UUID.class), rs.getObject("ends_at", LocalDateTime.class));
                });
        return result;
    }

    public record PaidTotals(long orders, long amount) {
    }

    /** account → tổng đơn PAID / tổng tiền đã trả (VND). */
    public Map<UUID, PaidTotals> paidTotalsByAccount(Collection<UUID> accountIds) {
        Map<UUID, PaidTotals> result = new HashMap<>();
        if (accountIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT account_id, COUNT(*) AS orders, COALESCE(SUM(amount), 0) AS amount FROM payment_orders
                WHERE account_id IN (:ids) AND status = 'PAID'
                GROUP BY account_id
                """, new MapSqlParameterSource("ids", accountIds),
                rs -> {
                    result.put(rs.getObject("account_id", UUID.class),
                            new PaidTotals(rs.getLong("orders"), rs.getLong("amount")));
                });
        return result;
    }

    // ── Helpers ─────────────────────────────────────────────────

    private long count(String sql, MapSqlParameterSource params) {
        Long value = jdbc.queryForObject(sql, params, Long.class);
        return value == null ? 0 : value;
    }

    private static MapSqlParameterSource range(LocalDateTime from, LocalDateTime to) {
        return new MapSqlParameterSource("from", from).addValue("to", to);
    }
}
