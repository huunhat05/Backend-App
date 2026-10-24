package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.login — LOGIN-01..10; CROSS-04,14.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplLoginTest {

    @Mock private AccountRepository accountRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private OtpService otpService;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private GoogleTokenService googleTokenService;
    @Mock private LoginAttemptService loginAttemptService;
    @Mock private MaintenanceState maintenanceState;

    @org.junit.jupiter.api.BeforeEach
    void maintenanceOff() {
        org.mockito.Mockito.lenient().when(maintenanceState.current()).thenReturn(MaintenanceState.Snapshot.OFF);
    }

    @InjectMocks
    private AuthServiceImpl authService;

    private static final String EMAIL = "user@example.com";

    private LoginRequest request(String email, String password) {
        return LoginRequest.builder().email(email).password(password).build();
    }

    private Account activeAccount(String passwordHash) {
        return Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash(passwordHash)
                .status(AccountStatus.ACTIVE).roles(Set.of(Role.builder().id(UUID.randomUUID()).name("USER").build()))
                .build();
    }

    // LOGIN-01: correct credentials -> tokens issued
    @Test
    @DisplayName("LOGIN-01: correct email/password issues an access+refresh token pair")
    void login_correctCredentials_issuesTokens() {
        Account account = activeAccount("bcrypt-hash");
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);
        when(jwtService.generateAccessToken(account)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(account.getId())).thenReturn("refresh-token");

        TokenResponse result = authService.login(request(EMAIL, "correct-password"));

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(result.getRefreshToken()).isEqualTo("refresh-token");
    }

    // LOGIN-02: wrong password -> INVALID_CREDENTIALS
    @Test
    @DisplayName("LOGIN-02: wrong password returns INVALID_CREDENTIALS")
    void login_wrongPassword_throwsInvalidCredentials() {
        Account account = activeAccount("bcrypt-hash");
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong-password", "bcrypt-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(request(EMAIL, "wrong-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    // LOGIN-03: no account for email -> INVALID_CREDENTIALS (same as wrong password, no enumeration)
    @Test
    @DisplayName("LOGIN-03: unknown email returns INVALID_CREDENTIALS (no enumeration)")
    void login_unknownEmail_throwsInvalidCredentials() {
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(request(EMAIL, "any-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    // LOGIN-04: UNVERIFIED account, correct password -> ACCOUNT_NOT_VERIFIED
    @Test
    @DisplayName("LOGIN-04: correct password on an UNVERIFIED account returns ACCOUNT_NOT_VERIFIED")
    void login_unverifiedAccountCorrectPassword_throwsAccountNotVerified() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("bcrypt-hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(request(EMAIL, "correct-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_VERIFIED);
    }

    // LOGIN-05: LOCKED account, correct password -> ACCOUNT_LOCKED
    @Test
    @DisplayName("LOGIN-05: correct password on a LOCKED account returns ACCOUNT_LOCKED")
    void login_lockedAccountCorrectPassword_throwsAccountLocked() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("bcrypt-hash")
                .status(AccountStatus.LOCKED).build();
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(request(EMAIL, "correct-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
    }

    // LOGIN-06/CROSS-04: Google-only account (random unknown password) -> any guessed password fails
    @Test
    @DisplayName("LOGIN-06/CROSS-04: Google-only account rejects any guessed password with INVALID_CREDENTIALS")
    void login_googleOnlyAccount_anyGuessedPassword_throwsInvalidCredentials() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("random-bcrypt-hash")
                .status(AccountStatus.ACTIVE).googleId("google-sub").build();
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("guessed-password", "random-bcrypt-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(request(EMAIL, "guessed-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    // LOGIN-07: Google-created account after reset-password -> new real password logs in
    @Test
    @DisplayName("LOGIN-07: Google-created account logs in with a password set via reset-password")
    void login_googleCreatedAccountWithResetPassword_succeeds() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("new-real-bcrypt-hash")
                .status(AccountStatus.ACTIVE).googleId("google-sub")
                .roles(Set.of(Role.builder().id(UUID.randomUUID()).name("USER").build())).build();
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("MyNewPassword1", "new-real-bcrypt-hash")).thenReturn(true);
        when(jwtService.generateAccessToken(account)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(account.getId())).thenReturn("refresh-token");

        TokenResponse result = authService.login(request(EMAIL, "MyNewPassword1"));

        assertThat(result.getAccessToken()).isEqualTo("access-token");
    }

    // LOGIN-08/CROSS-14/B5 — FIXED: repeated wrong-password attempts are now throttled after 5
    // failures within 15 minutes -- 429 too_many_login_attempts, WITHOUT checking the password,
    // even a correct one, while blocked. No longer tagged known-bug. LoginAttemptService is
    // mocked here (this class is pure Mockito, no real Redis), so its stateful counting behavior
    // is simulated locally with an AtomicInteger -- mirrors exactly what the real
    // LoginAttemptServiceImpl (Redis-backed, tested separately in LoginAttemptServiceImplTest)
    // would do across repeated calls for the same email.
    @Test
    @DisplayName("B5/LOGIN-08: 5 failed logins for the same email throttle further attempts for 15 minutes")
    void login_fiveConsecutiveFailures_shouldThrottleFurtherAttemptsEvenWithCorrectPassword() {
        Account account = activeAccount("bcrypt-hash");
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong-password", "bcrypt-hash")).thenReturn(false);

        java.util.concurrent.atomic.AtomicInteger failureCount = new java.util.concurrent.atomic.AtomicInteger(0);
        when(loginAttemptService.isBlocked(EMAIL)).thenAnswer(inv -> failureCount.get() >= 5);
        org.mockito.Mockito.doAnswer(inv -> {
            failureCount.incrementAndGet();
            return null;
        }).when(loginAttemptService).recordFailure(EMAIL);

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> authService.login(request(EMAIL, "wrong-password")))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        }

        // 6th attempt, even with the CORRECT password, is blocked -- password not even checked
        // (no passwordEncoder stub for "correct-password" needed: isBlocked() short-circuits
        // before passwordEncoder.matches() is ever called, proving the password truly isn't checked)
        assertThatThrownBy(() -> authService.login(request(EMAIL, "correct-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);

        // Blocking must remain temporary -- account status must not become LOCKED
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        // resetOnSuccess must never have been called (no successful login happened in this test)
        verify(loginAttemptService, never()).resetOnSuccess(any());
    }

    // Successful login resets the throttle counter (LoginAttemptService.resetOnSuccess called)
    @Test
    @DisplayName("login() resets the throttle counter on a successful login")
    void login_success_resetsThrottleCounter() {
        Account account = activeAccount("bcrypt-hash");
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);
        when(jwtService.generateAccessToken(account)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(account.getId())).thenReturn("refresh-token");

        authService.login(request(EMAIL, "correct-password"));

        verify(loginAttemptService).resetOnSuccess(EMAIL);
        verify(loginAttemptService, never()).recordFailure(any());
    }

    // Throttle check must run BEFORE the account lookup / password check -- a blocked email is
    // rejected without ever touching the repository or password encoder.
    @Test
    @DisplayName("login() rejects a blocked email before checking the account or password at all")
    void login_blockedEmail_shortCircuitsBeforeAccountLookup() {
        when(loginAttemptService.isBlocked(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> authService.login(request(EMAIL, "whatever")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);

        org.mockito.Mockito.verifyNoInteractions(accountRepository);
        org.mockito.Mockito.verifyNoInteractions(passwordEncoder);
        verify(loginAttemptService, never()).recordFailure(any());
    }

    // Non-existent email counts as a failure too -- no enumeration difference vs a real account
    @Test
    @DisplayName("login() records a throttle failure for a non-existent email, same as a wrong password")
    void login_unknownEmail_stillRecordsThrottleFailure() {
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(request(EMAIL, "any-password")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);

        verify(loginAttemptService).recordFailure(EMAIL);
    }

    // LOGIN-09: email case/whitespace variants resolve to the same account
    @Test
    @DisplayName("LOGIN-09: email is normalized (case/whitespace) before lookup")
    void login_emailWithCaseAndWhitespace_resolvesToSameAccount() {
        Account account = activeAccount("bcrypt-hash");
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);
        when(jwtService.generateAccessToken(account)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(account.getId())).thenReturn("refresh-token");

        TokenResponse result = authService.login(request("  User@Example.COM ", "correct-password"));

        assertThat(result.getAccessToken()).isEqualTo("access-token");
    }
}
