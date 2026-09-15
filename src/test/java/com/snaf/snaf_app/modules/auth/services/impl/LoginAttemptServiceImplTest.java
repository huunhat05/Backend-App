package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho LoginAttemptServiceImpl (B5). Dùng RedisSupported MOCK thuần (không phải
 * InMemoryRedisSupportedFactory) để có thể verify chính xác key/TTL truyền cho
 * redis.increment(...) — đây là điều InMemoryRedisSupportedFactory (bỏ qua TTL hoàn toàn) không
 * chứng minh được. Hành vi "chặn sau N lần fail trong 1 cửa sổ thời gian" được test bằng cách
 * điều khiển trực tiếp giá trị redis.getCounter(...) trả về (mô phỏng trạng thái Redis tại các
 * thời điểm khác nhau), thay vì dựa vào state thật xuyên nhiều lệnh gọi.
 */
@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceImplTest {

    private static final String EMAIL = "user@example.com";

    @Mock
    private RedisSupported redis;

    private LoginAttemptServiceImpl loginAttemptService;

    @BeforeEach
    void setUp() {
        loginAttemptService = new LoginAttemptServiceImpl(redis);
        ReflectionTestUtils.setField(loginAttemptService, "maxAttempts", 5L);
        ReflectionTestUtils.setField(loginAttemptService, "windowSeconds", 900L);
    }

    @Test
    @DisplayName("isBlocked: false when no failure recorded yet (counter 0)")
    void isBlocked_noFailures_returnsFalse() {
        when(redis.getCounter(RedisKeys.loginAttemptKey(EMAIL))).thenReturn(0L);

        assertThat(loginAttemptService.isBlocked(EMAIL)).isFalse();
    }

    @Test
    @DisplayName("isBlocked: false below the max-attempts threshold (4 < 5)")
    void isBlocked_belowThreshold_returnsFalse() {
        when(redis.getCounter(RedisKeys.loginAttemptKey(EMAIL))).thenReturn(4L);

        assertThat(loginAttemptService.isBlocked(EMAIL)).isFalse();
    }

    @Test
    @DisplayName("isBlocked: true once the counter reaches max-attempts (5 >= 5)")
    void isBlocked_atThreshold_returnsTrue() {
        when(redis.getCounter(RedisKeys.loginAttemptKey(EMAIL))).thenReturn(5L);

        assertThat(loginAttemptService.isBlocked(EMAIL)).isTrue();
    }

    @Test
    @DisplayName("isBlocked: true above max-attempts too (defensive, e.g. concurrent failures)")
    void isBlocked_aboveThreshold_returnsTrue() {
        when(redis.getCounter(RedisKeys.loginAttemptKey(EMAIL))).thenReturn(7L);

        assertThat(loginAttemptService.isBlocked(EMAIL)).isTrue();
    }

    // recordFailure() must increment the Redis counter with the configured window TTL (15 min = 900s)
    @Test
    @DisplayName("recordFailure: increments the counter with the configured 15-minute window TTL")
    void recordFailure_incrementsCounterWithWindowTtl() {
        loginAttemptService.recordFailure(EMAIL);

        verify(redis).increment(RedisKeys.loginAttemptKey(EMAIL), 900L);
    }

    // window-seconds is configurable via app.login-throttle.window-seconds -- verify the TTL
    // actually passed to Redis reflects whatever value is configured, not a hard-coded literal.
    @Test
    @DisplayName("recordFailure: TTL passed to Redis matches the configured window-seconds")
    void recordFailure_usesConfiguredWindowSeconds() {
        ReflectionTestUtils.setField(loginAttemptService, "windowSeconds", 120L);

        loginAttemptService.recordFailure(EMAIL);

        ArgumentCaptor<Long> ttlCaptor = ArgumentCaptor.forClass(Long.class);
        verify(redis).increment(eq(RedisKeys.loginAttemptKey(EMAIL)), ttlCaptor.capture());
        assertThat(ttlCaptor.getValue()).isEqualTo(120L);
    }

    @Test
    @DisplayName("resetOnSuccess: deletes the counter key")
    void resetOnSuccess_deletesCounterKey() {
        loginAttemptService.resetOnSuccess(EMAIL);

        verify(redis).delete(RedisKeys.loginAttemptKey(EMAIL));
    }

    // Email normalization: uppercase/whitespace variants must resolve to the same Redis key as
    // the already-normalized email AuthServiceImpl.login() passes in.
    @Test
    @DisplayName("Email with different case/whitespace resolves to the same underlying Redis key")
    void differentEmailCasing_resolvesToSameKey() {
        loginAttemptService.recordFailure("  User@Example.COM ");

        verify(redis).increment(RedisKeys.loginAttemptKey(EMAIL), 900L);
    }

    // Non-existent email is treated exactly the same as any other email -- no special-casing,
    // confirming no enumeration difference is introduced by the throttle layer itself.
    @Test
    @DisplayName("A never-seen email behaves identically -- no special no-op path for 'unknown' emails")
    void neverSeenEmail_behavesLikeAnyOtherEmail() {
        String unknownEmail = "never.registered@example.com";
        when(redis.getCounter(RedisKeys.loginAttemptKey(unknownEmail))).thenReturn(0L);

        assertThat(loginAttemptService.isBlocked(unknownEmail)).isFalse();
        loginAttemptService.recordFailure(unknownEmail);

        verify(redis).increment(RedisKeys.loginAttemptKey(unknownEmail), 900L);
        verify(redis, never()).delete(anyString());
    }
}
