package com.snaf.snaf_app.modules.subscription.services.impl;

import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig;
import com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig.PlanLimits;
import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import com.snaf.snaf_app.modules.subscription.entity.Subscription;
import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;
import com.snaf.snaf_app.modules.subscription.repository.SubscriptionRepository;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Gói hiện tại đọc thẳng từ bảng subscriptions (index account_id + expires_at) mỗi request —
 * không nhét vào JWT để nâng/hạ gói có hiệu lực ngay, không cần đăng nhập lại.
 * Mốc thời gian theo giờ VN (giống DateUtils).
 */
@Service
@RequiredArgsConstructor
public class EntitlementServiceImpl implements EntitlementService {

    private final SubscriptionRepository subscriptionRepository;
    private final AccountRepository accountRepository;
    private final PlanLimitsConfig planLimitsConfig;
    private final AiDailyQuota aiDailyQuota;

    @Override
    @Transactional(readOnly = true)
    public Plan currentPlan(UUID accountId) {
        return findActive(accountId).isPresent() ? Plan.PRO : Plan.FREE;
    }

    @Override
    @Transactional(readOnly = true)
    public PlanLimits limits(UUID accountId) {
        return planLimitsConfig.limitsOf(currentPlan(accountId));
    }

    @Override
    @Transactional(readOnly = true)
    public void assertHistoryAccess(UUID accountId, LocalDate date) {
        int historyDays = limits(accountId).historyDays();
        if (historyDays <= 0) return;
        LocalDate oldestAllowed = DateUtils.today().minusDays(historyDays - 1L);
        if (date.isBefore(oldestAllowed)) {
            throw new ApiException(ErrorCode.PRO_REQUIRED,
                    "Gói Free chỉ xem được " + historyDays + " ngày gần nhất. Nâng cấp Pro để xem toàn bộ lịch sử.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public EntitlementsResponse getEntitlements(UUID accountId) {
        Optional<Subscription> active = findActive(accountId);
        Plan plan = active.isPresent() ? Plan.PRO : Plan.FREE;
        PlanLimits limits = planLimitsConfig.limitsOf(plan);
        String id = accountId.toString();
        String today = DateUtils.today().toString();

        return EntitlementsResponse.builder()
                .plan(plan)
                .source(active.map(Subscription::getSource).orElse(null))
                .expiresAt(active.isPresent() ? subscriptionRepository.findCoverageEnd(accountId, now()).orElse(null) : null)
                .photoAnalysis(quota(RedisKeys.aiAnalyzeDailyKey(id, today), limits.photoAnalysisDaily()))
                .suggestion(quota(RedisKeys.aiSuggestionDailyKey(id, today), limits.suggestionDaily()))
                .coach(quota(RedisKeys.aiCoachDailyKey(id, today), limits.coachDaily()))
                .historyDays(limits.historyDays())
                .coachHistoryDays(limits.coachHistoryDays())
                .build();
    }

    @Override
    @Transactional
    public EntitlementsResponse grant(UUID accountId, int days, String note) {
        grant(accountId, days, SubscriptionSource.ADMIN, note);
        return getEntitlements(accountId);
    }

    @Override
    @Transactional
    public void grant(UUID accountId, int days, SubscriptionSource source, String note) {
        lockAccount(accountId);
        // Nối tiếp sau hạn xa nhất của mọi dòng chưa thu hồi/chưa hết hạn (kể cả dòng bắt đầu
        // ở tương lai) để không chồng lấn và không làm mất ngày.
        LocalDateTime now = now();
        LocalDateTime start = subscriptionRepository.findCoverageEnd(accountId, now).orElse(now);
        subscriptionRepository.save(Subscription.builder()
                .accountId(accountId)
                .plan(Plan.PRO)
                .source(source)
                .startsAt(start)
                .expiresAt(start.plusDays(days))
                .note(note)
                .build());
    }

    @Override
    @Transactional
    public EntitlementsResponse revoke(UUID accountId) {
        lockAccount(accountId);
        LocalDateTime now = now();
        subscriptionRepository.findNotExpired(accountId, now).forEach(s -> s.setRevokedAt(now));
        return getEntitlements(accountId);
    }

    /** Khóa dòng account (FOR UPDATE) để grant/revoke đồng thời của cùng account chạy tuần tự. */
    private void lockAccount(UUID accountId) {
        accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
    }

    private Optional<Subscription> findActive(UUID accountId) {
        return subscriptionRepository.findActive(accountId, now());
    }

    private EntitlementsResponse.Quota quota(String key, int limit) {
        long counter = aiDailyQuota.used(key);
        int used = (int) Math.min(counter, limit);
        int remaining = (int) Math.max(limit - counter, 0);
        return EntitlementsResponse.Quota.builder()
                .limit(limit)
                .used(used)
                .remaining(remaining)
                .build();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(DateUtils.VN_ZONE);
    }
}
