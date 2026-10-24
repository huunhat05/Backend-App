package com.snaf.snaf_app.modules.auth.services.impl;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.snaf.snaf_app.modules.auth.dto.request.ForgotPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.GoogleLoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ResetPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Cross-flow scenarios that genuinely span multiple calls to stateful collaborators
 * (refresh-token rotation/reuse, OTP consumption) — wires REAL OtpServiceImpl and
 * RefreshTokenServiceImpl (backed by an in-memory fake RedisSupported, see
 * InMemoryRedisSupportedFactory) instead of mocking them, so these behave like true
 * mini-integration tests without needing a real Redis/Postgres. AccountRepository/RoleRepository/
 * PasswordEncoder/JwtService/GoogleTokenService remain mocked (no DB, no real JWT signing needed).
 *
 * Covers CROSS-05 (Google account -> forgot -> reset -> password login works), the B3 known-bug
 * (reset-password should revoke existing sessions), and LOGOUT-04/05-style post-logout refresh
 * failure, all as pure Mockito-based unit tests per the no-Testcontainers constraint.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplCrossFlowTest {

    @Mock private AccountRepository accountRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private JwtService jwtService;
    @Mock private GoogleTokenService googleTokenService;
    @Mock private LoginAttemptService loginAttemptService;

    private AuthServiceImpl authService;
    private OtpServiceImpl otpService;
    private RefreshTokenServiceImpl refreshTokenService;
    private TokenBlacklistService tokenBlacklistService;
    private RedisSupported redis;

    private static final String EMAIL = "user@example.com";

    private static MaintenanceState maintenanceOff() {
        MaintenanceState state = org.mockito.Mockito.mock(MaintenanceState.class);
        org.mockito.Mockito.lenient().when(state.current()).thenReturn(MaintenanceState.Snapshot.OFF);
        return state;
    }

    @BeforeEach
    void setUp() {
        redis = InMemoryRedisSupportedFactory.create();

        otpService = new OtpServiceImpl(redis);
        ReflectionTestUtils.setField(otpService, "otpLength", 6);
        ReflectionTestUtils.setField(otpService, "maxSendsPerHour", 5L);
        ReflectionTestUtils.setField(otpService, "maxVerifyAttempts", 5L);
        ReflectionTestUtils.setField(otpService, "resendCooldownSeconds", 60L);

        refreshTokenService = new RefreshTokenServiceImpl(redis);
        tokenBlacklistService = new TokenBlacklistService(redis, jwtService);

        authService = new AuthServiceImpl(accountRepository, roleRepository, passwordEncoder,
                otpService, eventPublisher, jwtService, refreshTokenService, tokenBlacklistService,
                googleTokenService, loginAttemptService,
                org.mockito.Mockito.mock(com.snaf.snaf_app.modules.campaign.services.CampaignAttributionService.class),
                maintenanceOff());
    }

    // B4: cooldown giả lập trong bộ nhớ (InMemoryRedisSupportedFactory) KHÔNG tự hết hạn theo TTL
    // thật (xem javadoc factory đó) — test nào cần gọi otpService.generateOtp() 2 lần liên tiếp
    // cho CÙNG type+email (mô phỏng việc cooldown 60s đã trôi qua) phải tự xoá key cooldown bằng
    // helper này trước lần gọi thứ 2, nếu không sẽ luôn bị chặn TOO_MANY_REQUESTS giả do fake
    // không tự dọn TTL.
    private void clearOtpCooldown(String type, String email) {
        redis.delete(RedisKeys.otpCooldownKey(type, email));
    }

    private Account googleCreatedActiveAccount(UUID id) {
        return Account.builder().id(id).email(EMAIL).passwordHash("random-google-hash")
                .status(AccountStatus.ACTIVE).googleId("google-sub")
                .roles(Set.of(Role.builder().id(UUID.randomUUID()).name("USER").build())).build();
    }

    private void stubIssueTokens(Account account, String accessToken) {
        when(jwtService.generateAccessToken(account)).thenReturn(accessToken);
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
    }

    // CROSS-05: Google-created account uses forgot-password then reset-password then logs in
    // with the new password
    @Test
    @DisplayName("CROSS-05: Google-created account can forgot-password -> reset-password -> login with new password")
    void googleCreatedAccount_forgotPasswordResetThenLogin_succeeds() {
        UUID accountId = UUID.randomUUID();
        Account account = googleCreatedActiveAccount(accountId);

        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        authService.forgotPassword(ForgotPasswordRequest.builder().email(EMAIL).build());

        // Capture the OTP that was actually generated (real OtpServiceImpl) via a fresh call
        // through resetPassword using a wrong code first to prove wrong codes fail...
        assertThatThrownBy(() -> authService.resetPassword(
                ResetPasswordRequest.builder().email(EMAIL).otp("000000").newPassword("MyNewPassword1").build()))
                .isInstanceOf(ApiException.class);

        // ...then re-derive the real code by asking OtpService directly is not possible (mail is
        // the only channel) -- instead simulate the real flow by generating via the same
        // OtpService instance the service uses internally and reading it back through the event.
        // Simpler: call forgotPassword again is a resend (same live code), and OtpServiceImpl's
        // generateOtp() returns the code directly, so we read it that way here (mirrors what the
        // mailed event would contain).
        // B4: forgotPassword() above already called generateOtp() once internally (arming the 60s
        // cooldown) -- clear it so this second, test-only call isn't itself blocked by the (new,
        // correct) cooldown; see clearOtpCooldown() javadoc.
        clearOtpCooldown(com.snaf.snaf_app.modules.auth.services.AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);
        String otp = otpService.generateOtp(com.snaf.snaf_app.modules.auth.services.AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);

        when(passwordEncoder.encode("MyNewPassword1")).thenReturn("new-real-bcrypt-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword(ResetPasswordRequest.builder().email(EMAIL).otp(otp).newPassword("MyNewPassword1").build());

        assertThat(account.getPasswordHash()).isEqualTo("new-real-bcrypt-hash");

        // Now login with the new real password
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("MyNewPassword1", "new-real-bcrypt-hash")).thenReturn(true);
        stubIssueTokens(account, "access-after-reset");

        TokenResponse loginResult = authService.login(LoginRequest.builder().email(EMAIL).password("MyNewPassword1").build());
        assertThat(loginResult.getAccessToken()).isEqualTo("access-after-reset");
    }

    // B3/RESET-02/CROSS-13 — FIXED: resetPassword() now revokes every existing refresh-token
    // session for the account. Real end-to-end proof: login (real refresh token issued), then
    // resetPassword(), then attempt /refresh with the OLD token -- expected (and now actual)
    // behavior is TOKEN_INVALID. No longer tagged known-bug.
    @Test
    @DisplayName("B3: a refresh token issued before resetPassword() is rejected after the reset")
    void resetPassword_shouldRevokeSessions_oldRefreshTokenShouldBeRejectedAfterReset_B3() {
        UUID accountId = UUID.randomUUID();
        Account account = googleCreatedActiveAccount(accountId);
        account.setPasswordHash("old-hash");

        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(anyString(), org.mockito.ArgumentMatchers.eq("old-hash"))).thenReturn(true);
        stubIssueTokens(account, "access-before-reset");

        TokenResponse loginResult = authService.login(LoginRequest.builder().email(EMAIL).password("whatever").build());
        String oldRefreshToken = loginResult.getRefreshToken();

        // Now reset the password (real OTP flow)
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        String otp = otpService.generateOtp(com.snaf.snaf_app.modules.auth.services.AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);
        when(passwordEncoder.encode(anyString())).thenReturn("new-hash-after-reset");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword(ResetPasswordRequest.builder().email(EMAIL).otp(otp).newPassword("NewPassword1").build());

        // B3 fix in effect: the refresh token issued before the password reset was revoked by
        // revokeAllForAccount(), so rotate() now fails BEFORE ever reaching findWithRolesById()
        // (no stub needed for it here -- confirms the family died at the RefreshTokenService layer).
        assertThatThrownBy(() -> authService.refresh(RefreshTokenRequest.builder().refreshToken(oldRefreshToken).build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // CROSS-17/LOGOUT-04/05: after logout, both the refresh token and (via TokenBlacklistService)
    // the access token stop working
    @Test
    @DisplayName("CROSS-17: after logout, the old refresh token can no longer be rotated")
    void logout_thenRefreshWithSameToken_throwsTokenInvalid() {
        UUID accountId = UUID.randomUUID();
        Account account = googleCreatedActiveAccount(accountId);
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        stubIssueTokens(account, "access-token");

        TokenResponse loginResult = authService.login(LoginRequest.builder().email(EMAIL).password("whatever").build());

        authService.logout(RefreshTokenRequest.builder().refreshToken(loginResult.getRefreshToken()).build(), null);

        assertThatThrownBy(() -> authService.refresh(RefreshTokenRequest.builder().refreshToken(loginResult.getRefreshToken()).build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // REFRESH-03/CROSS-15: reuse of an already-rotated token through the full AuthServiceImpl.refresh()
    // path (not just RefreshTokenServiceImpl directly) revokes the whole family
    @Test
    @DisplayName("REFRESH-03/CROSS-15: replaying an already-rotated refresh token through refresh() is rejected")
    void refresh_replayOfAlreadyRotatedToken_throwsTokenInvalid() {
        UUID accountId = UUID.randomUUID();
        Account account = googleCreatedActiveAccount(accountId);
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);
        stubIssueTokens(account, "access-token");
        when(accountRepository.findWithRolesById(accountId)).thenReturn(Optional.of(account));

        TokenResponse loginResult = authService.login(LoginRequest.builder().email(EMAIL).password("whatever").build());
        String firstRefreshToken = loginResult.getRefreshToken();

        // First rotation succeeds
        authService.refresh(RefreshTokenRequest.builder().refreshToken(firstRefreshToken).build());

        // Replaying the OLD token is detected as reuse -> TOKEN_INVALID
        assertThatThrownBy(() -> authService.refresh(RefreshTokenRequest.builder().refreshToken(firstRefreshToken).build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // CROSS-08 duplicate of GOOGLE-04 (Google login into an UNVERIFIED account, now fixed) is
    // already fully covered in AuthServiceImplGoogleLoginTest#loginWithGoogle_existingUnverifiedAccount_rotatesPasswordInvalidatesOtpAndBecomesActive;
    // this test only adds the OTP-invalidation side-effect observed through a REAL OtpService
    // instance (rather than a mock verifying the call was made) -- proving a pending register OTP
    // set before the Google login truly can no longer be used afterwards.
    @Test
    @DisplayName("CROSS-08: a pending register OTP is truly unusable after Google-login activates an UNVERIFIED account")
    void googleLoginOnUnverifiedAccount_reallyInvalidatesPendingRegisterOtp() {
        UUID accountId = UUID.randomUUID();
        Account existing = Account.builder().id(accountId).email(EMAIL).passwordHash("attacker-set-hash")
                .status(AccountStatus.UNVERIFIED)
                .roles(Set.of(Role.builder().id(UUID.randomUUID()).name("USER").build())).build();

        String pendingOtp = otpService.generateOtp(com.snaf.snaf_app.modules.auth.services.AuthService.OTP_TYPE_REGISTER, EMAIL);

        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setEmail(EMAIL);
        payload.setSubject("google-sub-xyz");
        payload.setEmailVerified(true);
        payload.set("name", "Real User");

        GoogleLoginRequest request = GoogleLoginRequest.builder().idToken("raw-token").build();
        when(googleTokenService.verify("raw-token")).thenReturn(payload);
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode(anyString())).thenReturn("new-random-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        stubIssueTokens(existing, "access-token");

        authService.loginWithGoogle(request);

        // The OTP that was pending before the Google login must now be unusable
        assertThatThrownBy(() -> otpService.verifyOtp(com.snaf.snaf_app.modules.auth.services.AuthService.OTP_TYPE_REGISTER, EMAIL, pendingOtp))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }
}
