package com.snaf.snaf_app.modules.admin.services.impl;

import com.snaf.snaf_app.modules.admin.dto.response.DashboardOverviewResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardRevenueResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardSubscribersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardUsersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.ExpiringSubscriberResponse;
import com.snaf.snaf_app.modules.admin.repository.AdminStatsRepository;
import com.snaf.snaf_app.modules.admin.services.AdminDashboardService;
import com.snaf.snaf_app.modules.aiusage.pricing.GeminiPricingConfig;
import com.snaf.snaf_app.modules.aiusage.repository.AiUsageLogRepository;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import com.snaf.snaf_app.modules.billing.repository.PaymentTransactionRepository;
import com.snaf.snaf_app.modules.review.repository.AppReviewRepository;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.AdminDateRange;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin dashboard: doanh thu, người dùng trả tiền, tăng trưởng user, số liệu nhanh. Query ở
 * AdminStatsRepository; `from`/`to` theo contract AdminDateRange (lịch VN, mặc định tháng này).
 */
@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private static final int DEFAULT_EXPIRING_DAYS = 7;
    private static final int MAX_EXPIRING_DAYS = 90;
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminStatsRepository statsRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final AppReviewRepository reviewRepository;
    private final AiUsageLogRepository aiUsageLogRepository;
    private final GeminiPricingConfig pricingConfig;

    @Override
    @Transactional(readOnly = true)
    public DashboardOverviewResponse getOverview() {
        LocalDate today = DateUtils.today();
        LocalDateTime nowVn = nowVn();
        AdminDateRange todayRange = new AdminDateRange(today, today);
        AdminDateRange monthRange = new AdminDateRange(today.withDayOfMonth(1), today);

        AdminStatsRepository.RevenueTotals month = statsRepository.revenueTotals(monthRange.fromVn(), monthRange.toVn());
        PaymentTransactionRepository.PendingReconciliationView pending =
                transactionRepository.countUnresolved(PaymentTransactionStatus.NEEDS_ACTION);

        long reviewCount = 0;
        long reviewSum = 0;
        for (Object[] row : reviewRepository.overallDistribution()) {
            long count = ((Number) row[1]).longValue();
            reviewCount += count;
            reviewSum += ((Number) row[0]).longValue() * count;
        }
        AdminDateRange last7 = new AdminDateRange(today.minusDays(6), today);
        Object[] recent = reviewRepository.periodAggregate(last7.fromUtc(), last7.toUtc()).getFirst();

        var todayTotals = statsRepository.revenueTotals(todayRange.fromVn(), todayRange.toVn());

        return DashboardOverviewResponse.builder()
                .today(today)
                .revenueToday(todayTotals.revenue())
                .paidOrdersToday(todayTotals.orders())
                .revenueThisMonth(month.revenue())
                .paidOrdersThisMonth(month.orders())
                .activePro(statsRepository.activePro(nowVn))
                .activePaying(statsRepository.activePaying(nowVn))
                .newUsersToday(statsRepository.newUsers(todayRange.fromUtc(), todayRange.toUtc()))
                .dau(statsRepository.activeUsersSince(nowUtc().minusDays(1)))
                .pendingOrders(statsRepository.pendingOrdersNow(nowVn))
                .reconciliationCount(nz(pending.getCount()))
                .reconciliationAmount(nz(pending.getAmount()))
                .reviewCount(reviewCount)
                .reviewAverage(reviewCount == 0 ? null : ratio(reviewSum, reviewCount, 2))
                .negativeReviewsLast7Days(((Number) recent[3]).longValue())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardRevenueResponse getRevenue(String rawFrom, String rawTo) {
        AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
        AdminDateRange prev = range.previous();

        AdminStatsRepository.RevenueTotals totals = statsRepository.revenueTotals(range.fromVn(), range.toVn());
        AdminStatsRepository.RevenueTotals previous = statsRepository.revenueTotals(prev.fromVn(), prev.toVn());
        AdminStatsRepository.PayerKinds kinds = statsRepository.payerKinds(range.fromVn(), range.toVn());
        AdminStatsRepository.CashTotals cash = statsRepository.cash(range.fromVn(), range.toVn());

        BigDecimal aiCostVnd = pricingConfig.toVnd(
                aiUsageLogRepository.summaryForRange(range.fromUtc(), range.toUtc()).getCostUsd());

        return DashboardRevenueResponse.builder()
                .from(range.from())
                .to(range.to())
                .revenue(totals.revenue())
                .paidOrders(totals.orders())
                .payingUsers(totals.payers())
                .arppu(totals.payers() == 0 ? null : totals.revenue() / totals.payers())
                .previousRevenue(previous.revenue())
                .previousPaidOrders(previous.orders())
                .revenueChangePercent(changePercent(totals.revenue(), previous.revenue()))
                .newPayingUsers(kinds.newPayers())
                .renewalOrders(kinds.renewals())
                .cashReceived(cash.received())
                .cashRefunded(cash.refunded())
                .cashNet(cash.received() - cash.refunded())
                .aiCostVnd(aiCostVnd)
                .netRevenue(BigDecimal.valueOf(totals.revenue()).subtract(aiCostVnd))
                .byCycle(statsRepository.revenueByCycle(range.fromVn(), range.toVn()).stream()
                        .map(c -> DashboardRevenueResponse.CycleItem.builder()
                                .cycle(c.cycle()).orders(c.orders()).revenue(c.revenue()).build())
                        .toList())
                .checkout(checkout(statsRepository.ordersByStatus(range.fromUtc(), range.toUtc(), nowVn())))
                .daily(statsRepository.revenueDaily(range.fromVn(), range.toVn()).stream()
                        .map(d -> DashboardRevenueResponse.DailyItem.builder()
                                .date(d.date()).orders(d.orders()).revenue(d.revenue()).build())
                        .toList())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardSubscribersResponse getSubscribers(String rawFrom, String rawTo, int expiringDays) {
        AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
        int days = clampDays(expiringDays);
        LocalDateTime nowVn = nowVn();

        long activePro = statsRepository.activePro(nowVn);
        long activePaying = statsRepository.activePaying(nowVn);
        long activated = statsRepository.accountsByStatus().entrySet().stream()
                .filter(e -> !"UNVERIFIED".equals(e.getKey()))
                .mapToLong(Map.Entry::getValue)
                .sum();
        long everPaid = statsRepository.everPaid();
        AdminStatsRepository.PayerKinds kinds = statsRepository.payerKinds(range.fromVn(), range.toVn());

        return DashboardSubscribersResponse.builder()
                .from(range.from())
                .to(range.to())
                .activePro(activePro)
                .activePaying(activePaying)
                .activeGifted(activePro - activePaying)
                .activatedUsers(activated)
                .everPaid(everPaid)
                .conversionRate(activated == 0 ? null : ratio(everPaid * 100, activated, 2))
                .newPayingUsers(kinds.newPayers())
                .renewalOrders(kinds.renewals())
                .churnedUsers(statsRepository.churned(range.fromVn(), range.toVn(), nowVn))
                .expiringWithinDays(days)
                .expiringSoon(statsRepository.countExpiring(nowVn, nowVn.plusDays(days)))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ExpiringSubscriberResponse> getExpiring(int days, int page, int size) {
        int d = clampDays(days);
        int p = Math.max(page, 0);
        int s = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        LocalDateTime nowVn = nowVn();
        LocalDateTime until = nowVn.plusDays(d);

        long total = statsRepository.countExpiring(nowVn, until);
        List<ExpiringSubscriberResponse> content = statsRepository.expiring(nowVn, until, s, (long) p * s).stream()
                .map(r -> ExpiringSubscriberResponse.builder()
                        .accountId(r.accountId())
                        .email(r.email())
                        .fullName(r.fullName())
                        .expiresAt(r.endsAt())
                        .paying(r.lastPaidAt() != null)
                        .lastPaidAt(r.lastPaidAt())
                        .build())
                .toList();
        return PageResponse.<ExpiringSubscriberResponse>builder()
                .content(content)
                .page(p)
                .size(s)
                .totalElements(total)
                .totalPages((int) ((total + s - 1) / s))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardUsersResponse getUsers(String rawFrom, String rawTo) {
        AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
        AdminDateRange prev = range.previous();

        Map<String, Long> byStatus = new LinkedHashMap<>();
        byStatus.put("ACTIVE", 0L);
        byStatus.put("UNVERIFIED", 0L);
        byStatus.put("LOCKED", 0L);
        byStatus.putAll(statsRepository.accountsByStatus());
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long activated = total - byStatus.get("UNVERIFIED");
        long google = statsRepository.googleAccounts();

        long newUsers = statsRepository.newUsers(range.fromUtc(), range.toUtc());
        long previousNewUsers = statsRepository.newUsers(prev.fromUtc(), prev.toUtc());

        LocalDateTime nowUtc = nowUtc();
        long dau = statsRepository.activeUsersSince(nowUtc.minusDays(1));
        long mau = statsRepository.activeUsersSince(nowUtc.minusDays(30));

        return DashboardUsersResponse.builder()
                .from(range.from())
                .to(range.to())
                .totalAccounts(total)
                .byStatus(byStatus)
                .googleAccounts(google)
                .emailAccounts(activated - google)
                .newUsers(newUsers)
                .previousNewUsers(previousNewUsers)
                .newUsersChangePercent(changePercent(newUsers, previousNewUsers))
                .dau(dau)
                .wau(statsRepository.activeUsersSince(nowUtc.minusDays(7)))
                .mau(mau)
                .stickiness(mau == 0 ? null : ratio(dau * 100, mau, 2))
                .daily(statsRepository.usersDaily(range.fromUtc(), range.toUtc()).stream()
                        .map(d -> DashboardUsersResponse.DailyItem.builder()
                                .date(d.date()).newUsers(d.newUsers()).activeUsers(d.activeUsers()).build())
                        .toList())
                .build();
    }

    // ── Helpers ─────────────────────────────────────────────────

    private static DashboardRevenueResponse.Checkout checkout(Map<String, Long> raw) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (PaymentOrderStatus s : PaymentOrderStatus.values()) {
            byStatus.put(s.name(), raw.getOrDefault(s.name(), 0L));
        }
        long created = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long paid = byStatus.get(PaymentOrderStatus.PAID.name());
        return DashboardRevenueResponse.Checkout.builder()
                .created(created)
                .paid(paid)
                .expired(byStatus.get(PaymentOrderStatus.EXPIRED.name()))
                .canceled(byStatus.get(PaymentOrderStatus.CANCELED.name()))
                .pending(byStatus.get(PaymentOrderStatus.PENDING.name()))
                .paidRate(created == 0 ? null : ratio(paid * 100, created, 2))
                .byStatus(byStatus)
                .build();
    }

    /** (current − previous) / previous × 100, null nếu kỳ trước = 0. */
    private static BigDecimal changePercent(long current, long previous) {
        if (previous == 0) {
            return null;
        }
        return ratio((current - previous) * 100, previous, 2);
    }

    private static BigDecimal ratio(long numerator, long denominator, int scale) {
        return BigDecimal.valueOf(numerator).divide(BigDecimal.valueOf(denominator), scale, RoundingMode.HALF_UP);
    }

    private static int clampDays(int days) {
        if (days <= 0) {
            return DEFAULT_EXPIRING_DAYS;
        }
        if (days > MAX_EXPIRING_DAYS) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "days tối đa " + MAX_EXPIRING_DAYS);
        }
        return days;
    }

    private static long nz(Long v) {
        return v == null ? 0L : v;
    }

    private static LocalDateTime nowVn() {
        return LocalDateTime.now(DateUtils.VN_ZONE);
    }

    /** Cùng đồng hồ với created_at (BaseEntity auditing dùng giờ JVM — container chạy UTC). */
    private static LocalDateTime nowUtc() {
        return LocalDateTime.now();
    }
}
