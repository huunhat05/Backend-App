package com.snaf.snaf_app.modules.aiusage.repository;

import com.snaf.snaf_app.modules.aiusage.entity.AiUsageLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, UUID> {

    /** GET /users/{accountId}/logs — mới nhất trước. Cận trên `to` LÀ LOẠI TRỪ (exclusive). */
    Page<AiUsageLog> findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
            UUID accountId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    // Aggregate CASE WHEN dùng chung cho summary toàn hệ thống lẫn totals của 1 account —
    // xem AiUsageSummaryAggregateView (cùng shape, khác WHERE).
    String SUMMARY_SELECT = """
            SELECT COUNT(a) AS totalCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.SUCCESS THEN 1L ELSE 0L END) AS successCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.NO_FOOD THEN 1L ELSE 0L END) AS noFoodCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.FAILED THEN 1L ELSE 0L END) AS failedCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.CACHE_HIT THEN 1L ELSE 0L END) AS cacheHitCalls,
                   COALESCE(SUM(a.promptTokens), 0) AS promptTokens,
                   COALESCE(SUM(a.cachedTokens), 0) AS cachedTokens,
                   COALESCE(SUM(a.outputTokens), 0) AS outputTokens,
                   COALESCE(SUM(a.thinkingTokens), 0) AS thinkingTokens,
                   COALESCE(SUM(a.totalTokens), 0) AS totalTokens,
                   COALESCE(SUM(a.costUsd), 0) AS costUsd,
                   COUNT(DISTINCT a.accountId) AS activeUsers
            FROM AiUsageLog a
            """;

    /** GET /summary — tổng toàn hệ thống trong khoảng [from, to). */
    @Query(SUMMARY_SELECT + " WHERE a.createdAt >= :from AND a.createdAt < :to")
    AiUsageSummaryAggregateView summaryForRange(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** GET /users/{accountId}/logs — totals của riêng 1 account trong khoảng [from, to). */
    @Query(SUMMARY_SELECT + " WHERE a.accountId = :accountId AND a.createdAt >= :from AND a.createdAt < :to")
    AiUsageSummaryAggregateView summaryForAccount(@Param("accountId") UUID accountId,
                                                   @Param("from") LocalDateTime from,
                                                   @Param("to") LocalDateTime to);

    /**
     * GET /summary → daily[]. Ngày gộp theo lịch VN (created_at lưu naive-UTC vì JVM chạy
     * container mặc định UTC — xem Dockerfile không set TZ) nên phải quy đổi UTC → VN trước
     * khi ::date. Trả Object[] (java.sql.Date, calls, totalTokens, costUsd) — map thủ công
     * ở service để tránh phụ thuộc cách driver map kiểu ngày cho projection interface.
     */
    @Query(value = """
            SELECT (created_at AT TIME ZONE 'UTC' AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS d,
                   COUNT(*) AS calls,
                   COALESCE(SUM(total_tokens), 0) AS total_tokens,
                   COALESCE(SUM(cost_usd), 0) AS cost_usd
            FROM ai_usage_logs
            WHERE created_at >= :from AND created_at < :to
            GROUP BY d
            ORDER BY d
            """, nativeQuery = true)
    List<Object[]> dailyAggregate(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    String USERS_SELECT = """
            SELECT a.accountId AS accountId, acc.email AS email, acc.fullName AS fullName,
                   COUNT(a) AS calls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.SUCCESS THEN 1L ELSE 0L END) AS successCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.NO_FOOD THEN 1L ELSE 0L END) AS noFoodCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.FAILED THEN 1L ELSE 0L END) AS failedCalls,
                   SUM(CASE WHEN a.status = com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus.CACHE_HIT THEN 1L ELSE 0L END) AS cacheHitCalls,
                   COALESCE(SUM(a.totalTokens), 0) AS totalTokens,
                   COALESCE(SUM(a.costUsd), 0) AS costUsd,
                   MAX(a.createdAt) AS lastUsedAt
            FROM AiUsageLog a, com.snaf.snaf_app.modules.auth.entity.Account acc
            WHERE acc.id = a.accountId AND a.createdAt >= :from AND a.createdAt < :to
            GROUP BY a.accountId, acc.email, acc.fullName
            """;

    String USERS_COUNT = """
            SELECT COUNT(DISTINCT a.accountId) FROM AiUsageLog a
            WHERE a.createdAt >= :from AND a.createdAt < :to
            """;

    /** GET /users?sort=cost (mặc định). */
    @Query(value = USERS_SELECT + " ORDER BY SUM(a.costUsd) DESC", countQuery = USERS_COUNT)
    Page<AiUsageUserAggregateView> findUsersOrderByCostDesc(@Param("from") LocalDateTime from,
                                                             @Param("to") LocalDateTime to,
                                                             Pageable pageable);

    /** GET /users?sort=calls. */
    @Query(value = USERS_SELECT + " ORDER BY COUNT(a) DESC", countQuery = USERS_COUNT)
    Page<AiUsageUserAggregateView> findUsersOrderByCallsDesc(@Param("from") LocalDateTime from,
                                                              @Param("to") LocalDateTime to,
                                                              Pageable pageable);

    /** GET /users?sort=tokens. */
    @Query(value = USERS_SELECT + " ORDER BY SUM(a.totalTokens) DESC", countQuery = USERS_COUNT)
    Page<AiUsageUserAggregateView> findUsersOrderByTokensDesc(@Param("from") LocalDateTime from,
                                                               @Param("to") LocalDateTime to,
                                                               Pageable pageable);

    /** GET /users?sort=lastUsed. */
    @Query(value = USERS_SELECT + " ORDER BY MAX(a.createdAt) DESC", countQuery = USERS_COUNT)
    Page<AiUsageUserAggregateView> findUsersOrderByLastUsedDesc(@Param("from") LocalDateTime from,
                                                                 @Param("to") LocalDateTime to,
                                                                 Pageable pageable);
}
