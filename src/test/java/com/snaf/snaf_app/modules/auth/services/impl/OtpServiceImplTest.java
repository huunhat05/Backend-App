package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cho OtpServiceImpl, dùng RedisSupported giả lập trong bộ nhớ
 * (InMemoryRedisSupportedFactory) thay vì mock từng lệnh riêng lẻ — cho phép kiểm tra
 * logic thật xuyên nhiều lần gọi liên tiếp (rate limit, đếm sai, reuse cùng OTP...)
 * mà không cần Redis thật. TTL thật (OTP-10, hết hạn tự nhiên) không mô phỏng được ở đây
 * — xem báo cáo test cho danh sách kịch bản cần môi trường integration.
 *
 * B4: cooldown giữa 2 lần generateOtp() liên tiếp cũng KHÔNG tự hết hạn trong fake này (TTL bị
 * bỏ qua hoàn toàn, xem javadoc InMemoryRedisSupportedFactory) — mọi test cần gọi generateOtp()
 * 2 lần "thành công" liên tiếp cho CÙNG type+email (mô phỏng 60s đã trôi qua) phải tự xoá cooldown
 * key bằng clearCooldown() trước lần gọi thứ 2, nếu không sẽ luôn bị chặn TOO_MANY_REQUESTS.
 */
class OtpServiceImplTest {

    private static final String EMAIL = "user@example.com";
    private static final String TYPE = "register";

    private OtpServiceImpl otpService;
    private RedisSupported redis;

    @BeforeEach
    void setUp() {
        redis = InMemoryRedisSupportedFactory.create();
        otpService = new OtpServiceImpl(redis);
        ReflectionTestUtils.setField(otpService, "otpLength", 6);
        ReflectionTestUtils.setField(otpService, "maxSendsPerHour", 5L);
        ReflectionTestUtils.setField(otpService, "maxVerifyAttempts", 5L);
        ReflectionTestUtils.setField(otpService, "resendCooldownSeconds", 60L);
    }

    private void clearCooldown() {
        redis.delete(RedisKeys.otpCooldownKey(TYPE, EMAIL));
    }

    // OTP-01 (support): generate then verify with the correct code succeeds and OTP is consumed
    @Test
    @DisplayName("OTP-01: generate then verify correct code succeeds, single-use")
    void generateOtp_thenVerifyCorrectCode_succeedsAndConsumesOtp() {
        String otp = otpService.generateOtp(TYPE, EMAIL);

        otpService.verifyOtp(TYPE, EMAIL, otp);

        // OTP-05: reuse of the now-deleted code fails as expired
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, otp))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }

    // OTP-02: wrong OTP -> OTP_INVALID, attempt counter increments
    @Test
    @DisplayName("OTP-02: wrong code returns OTP_INVALID")
    void verifyOtp_wrongCode_throwsOtpInvalid() {
        otpService.generateOtp(TYPE, EMAIL);

        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_INVALID);
    }

    // OTP-03: no OTP ever generated -> OTP_EXPIRED
    @Test
    @DisplayName("OTP-03: no OTP generated returns OTP_EXPIRED")
    void verifyOtp_noOtpGenerated_throwsOtpExpired() {
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "123456"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }

    // OTP-04: 5 consecutive wrong attempts -> TOO_MANY_REQUESTS, OTP deleted so a subsequent
    // correct value fails as OTP_EXPIRED
    @Test
    @DisplayName("OTP-04: exceeding max verify attempts locks out and deletes the OTP")
    void verifyOtp_exceedsMaxAttempts_throwsTooManyRequestsAndDeletesOtp() {
        String otp = otpService.generateOtp(TYPE, EMAIL);

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.OTP_INVALID);
        }

        // 5th wrong attempt hits the cap
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);

        // Even the correct code now fails: the attempt-count check runs BEFORE the stored-value
        // lookup (OtpServiceImpl.java:68-71), so once capped, EVERY subsequent call for this
        // type/email keeps throwing TOO_MANY_REQUESTS (not OTP_EXPIRED) until a fresh OTP is
        // generated (which resets the attempt counter).
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, otp))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // RESEND-02: resend while OTP is still live re-sends the SAME code (does not rotate it).
    // B4 cooldown (60s) cleared here to simulate that window having passed -- the cooldown and
    // "live OTP reused" behaviors are independent (see B4 test below for the cooldown itself).
    @Test
    @DisplayName("RESEND-02: resend while OTP still live returns the same code")
    void generateOtp_calledTwiceWhileLive_returnsSameCode() {
        String first = otpService.generateOtp(TYPE, EMAIL);
        clearCooldown();
        String second = otpService.generateOtp(TYPE, EMAIL);

        assertThat(second).isEqualTo(first);
    }

    // RESEND-02 (attempt counter untouched by resend): a wrong attempt recorded before a resend
    // is NOT reset by generateOtp() while the OTP is still live (same code = same attempt budget)
    @Test
    @DisplayName("RESEND-02: attempt counter is not reset by a resend of the same live OTP")
    void generateOtp_whileLive_doesNotResetAttemptCounter() {
        String otp = otpService.generateOtp(TYPE, EMAIL);
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                .isInstanceOf(ApiException.class);

        // resend (same code returned) -- clear B4 cooldown first, see class javadoc
        clearCooldown();
        otpService.generateOtp(TYPE, EMAIL);

        // 4 more wrong attempts should hit the cap at the 5th total wrong attempt, not restart at 1
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.OTP_INVALID);
        }
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000"))
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);

        // Attempt-count check runs before the stored-value lookup, so once capped, even the
        // correct code keeps throwing TOO_MANY_REQUESTS (not OTP_EXPIRED).
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, otp))
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // RESEND-03: 6th send within the same rolling hour -> TOO_MANY_REQUESTS
    @Test
    @DisplayName("RESEND-03: 6th generateOtp call within the hourly cap throws TOO_MANY_REQUESTS")
    void generateOtp_exceedsHourlyCap_throwsTooManyRequests() {
        // Each call must produce a "used" OTP (verified) so the next call is a fresh send,
        // not a live-OTP resend, and therefore actually increments the rate-limit counter each time.
        // B4 cooldown cleared between iterations -- this loop specifically tests the HOURLY cap,
        // not the cooldown (a real caller would only hit this over the course of an hour, by
        // which point each 60s cooldown window would have naturally elapsed).
        for (int i = 0; i < 5; i++) {
            clearCooldown();
            String otp = otpService.generateOtp(TYPE, EMAIL);
            otpService.verifyOtp(TYPE, EMAIL, otp);
        }
        clearCooldown();

        assertThatThrownBy(() -> otpService.generateOtp(TYPE, EMAIL))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // RESEND-04 / B4 — FIXED: a short (60s) per-email+type cooldown now rejects an immediate
    // second generateOtp() call, well before the hourly cap. No longer tagged known-bug.
    @Test
    @DisplayName("B4: immediate second resend is rejected by the per-request cooldown")
    void generateOtp_secondCallImmediatelyAfterFirst_shouldBeRejectedByCooldown_B4() {
        otpService.generateOtp(TYPE, EMAIL);

        assertThatThrownBy(() -> otpService.generateOtp(TYPE, EMAIL))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // invalidate(): used by the Google-login-into-UNVERIFIED-account fix (B1) to clear a pending
    // register OTP without needing to know/verify it. Idempotent when nothing is pending.
    @Test
    @DisplayName("invalidate() deletes a pending OTP and its attempt counter, idempotent when none pending")
    void invalidate_deletesPendingOtpAndAttemptCounter_idempotent() {
        String otp = otpService.generateOtp(TYPE, EMAIL);
        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, "000000")); // record 1 wrong attempt

        otpService.invalidate(TYPE, EMAIL);

        assertThatThrownBy(() -> otpService.verifyOtp(TYPE, EMAIL, otp))
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);

        // idempotent: calling again with nothing pending does not throw
        otpService.invalidate(TYPE, EMAIL);
    }

    // Type binding: an OTP generated for "register" must not verify against "reset_password"
    @Test
    @DisplayName("OTP is bound to its type: register OTP does not verify under reset_password type")
    void verifyOtp_wrongType_treatedAsNoOtp() {
        String otp = otpService.generateOtp(TYPE, EMAIL);

        assertThatThrownBy(() -> otpService.verifyOtp("reset_password", EMAIL, otp))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }
}
