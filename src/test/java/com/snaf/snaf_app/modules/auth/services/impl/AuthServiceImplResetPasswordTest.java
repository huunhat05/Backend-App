package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.ResetPasswordRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.resetPassword — RESET-01,03..08,10; CROSS-13/B3.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplResetPasswordTest {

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

    @InjectMocks
    private AuthServiceImpl authService;

    private static final String EMAIL = "user@example.com";

    private ResetPasswordRequest request(String otp, String newPassword) {
        return ResetPasswordRequest.builder().email(EMAIL).otp(otp).newPassword(newPassword).build();
    }

    // RESET-01: ACTIVE account, valid OTP -> password updated
    @Test
    @DisplayName("RESET-01: valid OTP updates the password of an ACTIVE account")
    void resetPassword_validOtp_updatesPassword() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("old-hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.encode("NewPassword1")).thenReturn("new-encoded-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword(request("123456", "NewPassword1"));

        assertThat(account.getPasswordHash()).isEqualTo("new-encoded-hash");
        verify(otpService).verifyOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL, "123456");
    }

    // RESET-02/CROSS-13/B3 — FIXED: resetPassword() now revokes ALL existing refresh-token
    // sessions for the account (every device logged out) via
    // RefreshTokenService.revokeAllForAccount(accountId) (B2). No longer tagged known-bug.
    // See AuthServiceImplCrossFlowTest#resetPassword_shouldRevokeSessions_B3 for the full,
    // real-collaborator (non-mocked RefreshTokenServiceImpl) end-to-end proof of this scenario.
    @Test
    @DisplayName("B3/RESET-02: resetPassword() revokes every existing session for the account")
    void resetPassword_shouldRevokeAllExistingSessionsForAccount() {
        UUID accountId = UUID.randomUUID();
        Account account = Account.builder().id(accountId).email(EMAIL).passwordHash("old-hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.encode(any())).thenReturn("new-encoded-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword(request("123456", "NewPassword1"));

        verify(refreshTokenService).revokeAllForAccount(accountId);
    }

    // RESET-03: UNVERIFIED account -> ACCOUNT_NOT_VERIFIED
    @Test
    @DisplayName("RESET-03: resetting an UNVERIFIED account returns ACCOUNT_NOT_VERIFIED")
    void resetPassword_unverifiedAccount_throwsAccountNotVerified() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.resetPassword(request("123456", "NewPassword1")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_VERIFIED);

        verifyNoInteractions(otpService);
        verify(accountRepository, never()).save(any());
    }

    // RESET-04: LOCKED account -> ACCOUNT_LOCKED
    @Test
    @DisplayName("RESET-04: resetting a LOCKED account returns ACCOUNT_LOCKED")
    void resetPassword_lockedAccount_throwsAccountLocked() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.LOCKED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.resetPassword(request("123456", "NewPassword1")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
    }

    // RESET-05: no account for email -> ACCOUNT_NOT_FOUND (design decision: enumeration accepted)
    @Test
    @DisplayName("RESET-05: resetting for a non-existent email returns ACCOUNT_NOT_FOUND (accepted enumeration)")
    void resetPassword_unknownEmail_throwsAccountNotFound() {
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.resetPassword(request("123456", "NewPassword1")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);
    }

    // RESET-06: wrong OTP -> OTP_INVALID
    @Test
    @DisplayName("RESET-06: wrong OTP propagates OTP_INVALID")
    void resetPassword_wrongOtp_throwsOtpInvalid() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        doThrow(new ApiException(ErrorCode.OTP_INVALID))
                .when(otpService).verifyOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL, "000000");

        assertThatThrownBy(() -> authService.resetPassword(request("000000", "NewPassword1")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_INVALID);

        verify(accountRepository, never()).save(any());
    }

    // RESET-07/RESET-08/RESET-10: expired/absent OTP (including reuse, and Google account w/o
    // a prior forgot-password call) -> OTP_EXPIRED
    @Test
    @DisplayName("RESET-07/08/10: expired/absent/reused OTP propagates OTP_EXPIRED")
    void resetPassword_expiredOrAbsentOtp_throwsOtpExpired() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("random-hash")
                .status(AccountStatus.ACTIVE).googleId("google-sub").build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        doThrow(new ApiException(ErrorCode.OTP_EXPIRED))
                .when(otpService).verifyOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL, "123456");

        assertThatThrownBy(() -> authService.resetPassword(request("123456", "NewPassword1")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }

    // VALID-04: email normalization
    @Test
    @DisplayName("reset-password normalizes email (case/whitespace) before lookup")
    void resetPassword_emailWithCaseAndWhitespace_normalizedBeforeLookup() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("old-hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.encode(any())).thenReturn("new-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword(ResetPasswordRequest.builder()
                .email("  User@Example.COM ").otp("123456").newPassword("NewPassword1").build());

        verify(otpService).verifyOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL, "123456");
    }
}
