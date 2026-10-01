package com.snaf.snaf_app.modules.subscription.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig;
import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import com.snaf.snaf_app.modules.subscription.entity.Subscription;
import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;
import com.snaf.snaf_app.modules.subscription.repository.SubscriptionRepository;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntitlementServiceImplTest {

    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private AccountRepository accountRepository;

    private RedisSupported redis;
    private EntitlementServiceImpl service;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        PlanLimitsConfig config = new PlanLimitsConfig();
        ReflectionTestUtils.setField(config, "freePhotoAnalysisDaily", 3);
        ReflectionTestUtils.setField(config, "freeSuggestionDaily", 1);
        ReflectionTestUtils.setField(config, "freeCoachDaily", 5);
        ReflectionTestUtils.setField(config, "freeHistoryDays", 30);
        ReflectionTestUtils.setField(config, "freeCoachHistoryDays", 7);
        ReflectionTestUtils.setField(config, "proPhotoAnalysisDaily", 30);
        ReflectionTestUtils.setField(config, "proSuggestionDaily", 20);
        ReflectionTestUtils.setField(config, "proCoachDaily", 20);
        redis = InMemoryRedisSupportedFactory.create();
        service = new EntitlementServiceImpl(subscriptionRepository, accountRepository, config, new AiDailyQuota(redis));
    }

    private void givenPro() {
        LocalDateTime now = LocalDateTime.now(DateUtils.VN_ZONE);
        when(subscriptionRepository.findActive(eq(ACCOUNT_ID), any())).thenReturn(Optional.of(Subscription.builder()
                .accountId(ACCOUNT_ID).plan(Plan.PRO).source(SubscriptionSource.ADMIN)
                .startsAt(now.minusDays(1)).expiresAt(now.plusDays(29)).build()));
    }

    private void givenFree() {
        when(subscriptionRepository.findActive(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
    }

    @Test
    void entitlements_free_returnsFreeLimitsAndTodayUsage() {
        givenFree();
        String today = DateUtils.today().toString();
        redis.increment(RedisKeys.aiAnalyzeDailyKey(ACCOUNT_ID.toString(), today), 60);
        redis.increment(RedisKeys.aiAnalyzeDailyKey(ACCOUNT_ID.toString(), today), 60);

        EntitlementsResponse res = service.getEntitlements(ACCOUNT_ID);

        assertThat(res.getPlan()).isEqualTo(Plan.FREE);
        assertThat(res.getPhotoAnalysis().getLimit()).isEqualTo(3);
        assertThat(res.getPhotoAnalysis().getUsed()).isEqualTo(2);
        assertThat(res.getPhotoAnalysis().getRemaining()).isEqualTo(1);
        assertThat(res.getSuggestion().getLimit()).isEqualTo(1);
        assertThat(res.getCoach().getLimit()).isEqualTo(5);
        assertThat(res.getHistoryDays()).isEqualTo(30);
        assertThat(res.getCoachHistoryDays()).isEqualTo(7);
    }

    @Test
    void entitlements_pro_returnsProLimitsUnlimitedHistory() {
        givenPro();
        when(subscriptionRepository.findCoverageEnd(eq(ACCOUNT_ID), any()))
                .thenReturn(Optional.of(LocalDateTime.now(DateUtils.VN_ZONE).plusDays(29)));

        EntitlementsResponse res = service.getEntitlements(ACCOUNT_ID);

        assertThat(res.getPlan()).isEqualTo(Plan.PRO);
        assertThat(res.getExpiresAt()).isNotNull();
        assertThat(res.getPhotoAnalysis().getLimit()).isEqualTo(30);
        assertThat(res.getHistoryDays()).isZero();
    }

    @Test
    void historyAccess_freeWithin30Days_ok_olderThrowsProRequired() {
        givenFree();
        assertThatCode(() -> service.assertHistoryAccess(ACCOUNT_ID, DateUtils.today().minusDays(29)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> service.assertHistoryAccess(ACCOUNT_ID, DateUtils.today().minusDays(30)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRO_REQUIRED);
    }

    @Test
    void historyAccess_pro_unlimited() {
        givenPro();
        assertThatCode(() -> service.assertHistoryAccess(ACCOUNT_ID, DateUtils.today().minusYears(3)))
                .doesNotThrowAnyException();
    }

    @Test
    void entitlements_pro_expiresAtIsCoverageEnd() {
        givenPro();
        LocalDateTime end = LocalDateTime.now(DateUtils.VN_ZONE).plusDays(59);
        when(subscriptionRepository.findCoverageEnd(eq(ACCOUNT_ID), any())).thenReturn(Optional.of(end));

        assertThat(service.getEntitlements(ACCOUNT_ID).getExpiresAt()).isEqualTo(end);
    }

    @Test
    void entitlements_quotaOverLimit_usedCappedRemainingZero() {
        givenFree();
        String key = RedisKeys.aiAnalyzeDailyKey(ACCOUNT_ID.toString(), DateUtils.today().toString());
        for (int i = 0; i < 5; i++) redis.increment(key, 60);

        EntitlementsResponse res = service.getEntitlements(ACCOUNT_ID);

        assertThat(res.getPhotoAnalysis().getUsed()).isEqualTo(3);
        assertThat(res.getPhotoAnalysis().getRemaining()).isZero();
    }

    @Test
    void grant_extendsFromFarthestNonExpiredRow_includingFutureRows() {
        when(accountRepository.findByIdForUpdate(ACCOUNT_ID)).thenReturn(Optional.of(new Account()));
        LocalDateTime coverageEnd = LocalDateTime.now(DateUtils.VN_ZONE).plusDays(59);
        when(subscriptionRepository.findCoverageEnd(eq(ACCOUNT_ID), any())).thenReturn(Optional.of(coverageEnd));

        service.grant(ACCOUNT_ID, 30, "tặng");

        ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(saved.capture());
        assertThat(saved.getValue().getStartsAt()).isEqualTo(coverageEnd);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(coverageEnd.plusDays(30));
        assertThat(saved.getValue().getSource()).isEqualTo(SubscriptionSource.ADMIN);
    }

    @Test
    void grant_noCoverage_startsNow() {
        when(accountRepository.findByIdForUpdate(ACCOUNT_ID)).thenReturn(Optional.of(new Account()));
        when(subscriptionRepository.findCoverageEnd(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
        LocalDateTime before = LocalDateTime.now(DateUtils.VN_ZONE);

        service.grant(ACCOUNT_ID, 7, null);

        ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(saved.capture());
        assertThat(saved.getValue().getStartsAt()).isAfterOrEqualTo(before);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(saved.getValue().getStartsAt().plusDays(7));
    }

    @Test
    void grant_unknownAccount_throwsNotFound() {
        when(accountRepository.findByIdForUpdate(ACCOUNT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.grant(ACCOUNT_ID, 7, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void quota_rejectedRequestsDoNotIncrement_andReleaseRefunds() {
        AiDailyQuota quota = new AiDailyQuota(redis);
        assertThat(quota.checkAndIncrement("k", 2, ErrorCode.AI_DAILY_LIMIT_EXCEEDED)).isEqualTo(1);
        assertThat(quota.checkAndIncrement("k", 2, ErrorCode.AI_DAILY_LIMIT_EXCEEDED)).isEqualTo(2);
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> quota.checkAndIncrement("k", 2, ErrorCode.AI_DAILY_LIMIT_EXCEEDED))
                    .isInstanceOf(ApiException.class);
        }
        assertThat(quota.used("k")).isEqualTo(2);

        quota.release("k");
        assertThat(quota.used("k")).isEqualTo(1);
        quota.release("k");
        quota.release("k");
        assertThat(quota.used("k")).isZero();
    }
}
