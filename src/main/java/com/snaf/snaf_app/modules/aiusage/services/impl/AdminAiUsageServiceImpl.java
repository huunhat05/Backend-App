package com.snaf.snaf_app.modules.aiusage.services.impl;

import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageAccountResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageDailyResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageLogItemResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageSummaryResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserLogsResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserResponse;
import com.snaf.snaf_app.modules.aiusage.entity.AiUsageLog;
import com.snaf.snaf_app.modules.aiusage.pricing.GeminiPricingConfig;
import com.snaf.snaf_app.modules.aiusage.repository.AiUsageLogRepository;
import com.snaf.snaf_app.modules.aiusage.repository.AiUsageSummaryAggregateView;
import com.snaf.snaf_app.modules.aiusage.repository.AiUsageUserAggregateView;
import com.snaf.snaf_app.modules.aiusage.services.AdminAiUsageService;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Admin dashboard cho ai_usage_logs (GET /summary, /users, /users/{id}/logs).
 *
 * created_at của AiUsageLog là LocalDateTime "naive" ghi theo giờ hệ thống (container chạy
 * UTC mặc định — xem Dockerfile không set TZ, giống mọi entity khác dùng BaseEntity).
 * `from`/`to` do client truyền là NGÀY THEO GIỜ VN (contract chung B1/B2) nên phải quy đổi
 * mốc [từ 00:00 VN, đến 00:00 VN ngày kế tiếp) sang giờ UTC trước khi lọc created_at.
 */
@Service
@RequiredArgsConstructor
public class AdminAiUsageServiceImpl implements AdminAiUsageService {

    private static final long MAX_RANGE_DAYS = 366;
    private static final int MAX_PAGE_SIZE = 100;

    private final AiUsageLogRepository aiUsageLogRepository;
    private final AccountRepository accountRepository;
    private final GeminiPricingConfig pricingConfig;

    @Override
    @Transactional(readOnly = true)
    public AiUsageSummaryResponse getSummary(String rawFrom, String rawTo) {
        LocalDate from = resolveFrom(rawFrom);
        LocalDate to = resolveTo(rawTo);
        validateRange(from, to);

        LocalDateTime fromUtc = toUtcStart(from);
        LocalDateTime toUtc = toUtcExclusiveEnd(to);

        AiUsageSummaryAggregateView agg = aiUsageLogRepository.summaryForRange(fromUtc, toUtc);
        List<AiUsageDailyResponse> daily = aiUsageLogRepository.dailyAggregate(fromUtc, toUtc).stream()
                .map(this::toDailyResponse)
                .toList();

        BigDecimal costUsd = nzUsd(agg.getCostUsd());
        return AiUsageSummaryResponse.builder()
                .from(from)
                .to(to)
                .totalCalls(nz(agg.getTotalCalls()))
                .successCalls(nz(agg.getSuccessCalls()))
                .noFoodCalls(nz(agg.getNoFoodCalls()))
                .failedCalls(nz(agg.getFailedCalls()))
                .cacheHitCalls(nz(agg.getCacheHitCalls()))
                .promptTokens(nz(agg.getPromptTokens()))
                .cachedTokens(nz(agg.getCachedTokens()))
                .outputTokens(nz(agg.getOutputTokens()))
                .thinkingTokens(nz(agg.getThinkingTokens()))
                .totalTokens(nz(agg.getTotalTokens()))
                .costUsd(costUsd)
                .costVnd(pricingConfig.toVnd(costUsd))
                .activeUsers(nz(agg.getActiveUsers()))
                .daily(daily)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AiUsageUserResponse> getUsers(String rawFrom, String rawTo, int page, int size, String sort) {
        LocalDate from = resolveFrom(rawFrom);
        LocalDate to = resolveTo(rawTo);
        validateRange(from, to);

        LocalDateTime fromUtc = toUtcStart(from);
        LocalDateTime toUtc = toUtcExclusiveEnd(to);
        Pageable pageable = PageRequest.of(Math.max(page, 0), clampSize(size));

        Page<AiUsageUserAggregateView> result = switch (normalizeSort(sort)) {
            case "calls" -> aiUsageLogRepository.findUsersOrderByCallsDesc(fromUtc, toUtc, pageable);
            case "tokens" -> aiUsageLogRepository.findUsersOrderByTokensDesc(fromUtc, toUtc, pageable);
            case "lastUsed" -> aiUsageLogRepository.findUsersOrderByLastUsedDesc(fromUtc, toUtc, pageable);
            default -> aiUsageLogRepository.findUsersOrderByCostDesc(fromUtc, toUtc, pageable);
        };

        return PageResponse.of(result.map(this::toUserResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public AiUsageUserLogsResponse getUserLogs(UUID accountId, String rawFrom, String rawTo, int page, int size) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        LocalDate from = resolveFrom(rawFrom);
        LocalDate to = resolveTo(rawTo);
        validateRange(from, to);

        LocalDateTime fromUtc = toUtcStart(from);
        LocalDateTime toUtc = toUtcExclusiveEnd(to);
        Pageable pageable = PageRequest.of(Math.max(page, 0), clampSize(size));

        Page<AiUsageLog> logs = aiUsageLogRepository
                .findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
                        accountId, fromUtc, toUtc, pageable);

        AiUsageSummaryAggregateView agg = aiUsageLogRepository.summaryForAccount(accountId, fromUtc, toUtc);
        BigDecimal costUsd = nzUsd(agg.getCostUsd());

        AiUsageUserResponse totals = AiUsageUserResponse.builder()
                .accountId(accountId)
                .email(account.getEmail())
                .fullName(account.getFullName())
                .calls(nz(agg.getTotalCalls()))
                .successCalls(nz(agg.getSuccessCalls()))
                .noFoodCalls(nz(agg.getNoFoodCalls()))
                .failedCalls(nz(agg.getFailedCalls()))
                .cacheHitCalls(nz(agg.getCacheHitCalls()))
                .totalTokens(nz(agg.getTotalTokens()))
                .costUsd(costUsd)
                .costVnd(pricingConfig.toVnd(costUsd))
                .lastUsedAt(logs.getContent().isEmpty() ? null : logs.getContent().getFirst().getCreatedAt())
                .build();

        AiUsageAccountResponse user = AiUsageAccountResponse.builder()
                .accountId(accountId)
                .email(account.getEmail())
                .fullName(account.getFullName())
                .build();

        return AiUsageUserLogsResponse.builder()
                .user(user)
                .totals(totals)
                .logs(PageResponse.of(logs.map(this::toLogItem)))
                .build();
    }

    // ── Helpers ─────────────────────────────────────────────────

    private LocalDate resolveFrom(String raw) {
        if (raw == null || raw.isBlank()) {
            return DateUtils.today().withDayOfMonth(1);
        }
        return parseIsoDate(raw);
    }

    private LocalDate resolveTo(String raw) {
        if (raw == null || raw.isBlank()) {
            return DateUtils.today();
        }
        return parseIsoDate(raw);
    }

    private static LocalDate parseIsoDate(String raw) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Định dạng ngày không hợp lệ (yyyy-MM-dd)");
        }
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "`from` phải trước hoặc bằng `to`");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Khoảng thời gian tối đa 366 ngày");
        }
    }

    /** 00:00 ngày `date` theo giờ VN, quy đổi sang giờ UTC (khớp cách BaseEntity ghi created_at). */
    private static LocalDateTime toUtcStart(LocalDate date) {
        return date.atStartOfDay(DateUtils.VN_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** Cận trên loại trừ — 00:00 ngày kế tiếp theo giờ VN, quy đổi UTC. */
    private static LocalDateTime toUtcExclusiveEnd(LocalDate date) {
        return toUtcStart(date.plusDays(1));
    }

    private static int clampSize(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }

    private static String normalizeSort(String sort) {
        if (sort == null) {
            return "cost";
        }
        return switch (sort.trim().toLowerCase()) {
            case "calls" -> "calls";
            case "tokens" -> "tokens";
            case "lastused" -> "lastUsed";
            default -> "cost";
        };
    }

    private static long nz(Long v) {
        return v == null ? 0L : v;
    }

    /** null/0 → BigDecimal.ZERO: số 0 có scale 8 bị Jackson in thành "0E-8". */
    private static BigDecimal nzUsd(BigDecimal v) {
        return v == null || v.signum() == 0 ? BigDecimal.ZERO : v;
    }

    private AiUsageUserResponse toUserResponse(AiUsageUserAggregateView v) {
        BigDecimal costUsd = nzUsd(v.getCostUsd());
        return AiUsageUserResponse.builder()
                .accountId(v.getAccountId())
                .email(v.getEmail())
                .fullName(v.getFullName())
                .calls(nz(v.getCalls()))
                .successCalls(nz(v.getSuccessCalls()))
                .noFoodCalls(nz(v.getNoFoodCalls()))
                .failedCalls(nz(v.getFailedCalls()))
                .cacheHitCalls(nz(v.getCacheHitCalls()))
                .totalTokens(nz(v.getTotalTokens()))
                .costUsd(costUsd)
                .costVnd(pricingConfig.toVnd(costUsd))
                .lastUsedAt(v.getLastUsedAt())
                .build();
    }

    private AiUsageLogItemResponse toLogItem(AiUsageLog l) {
        return AiUsageLogItemResponse.builder()
                .id(l.getId())
                .createdAt(l.getCreatedAt())
                .status(l.getStatus().name())
                .model(l.getModel())
                .promptTokens(l.getPromptTokens())
                .cachedTokens(l.getCachedTokens())
                .outputTokens(l.getOutputTokens())
                .thinkingTokens(l.getThinkingTokens())
                .totalTokens(l.getTotalTokens())
                .costUsd(nzUsd(l.getCostUsd()))
                .costVnd(pricingConfig.toVnd(l.getCostUsd()))
                .latencyMs(l.getLatencyMs())
                .hasNote(l.getHasNote())
                .errorCode(l.getErrorCode())
                .build();
    }

    /** row: [java.sql.Date|LocalDate day, Number calls, Number totalTokens, BigDecimal costUsd]. */
    private AiUsageDailyResponse toDailyResponse(Object[] row) {
        LocalDate date = row[0] instanceof Date sqlDate ? sqlDate.toLocalDate() : (LocalDate) row[0];
        long calls = ((Number) row[1]).longValue();
        long totalTokens = ((Number) row[2]).longValue();
        BigDecimal costUsd = nzUsd((BigDecimal) row[3]);
        return AiUsageDailyResponse.builder()
                .date(date)
                .calls(calls)
                .totalTokens(totalTokens)
                .costUsd(costUsd)
                .costVnd(pricingConfig.toVnd(costUsd))
                .build();
    }
}
