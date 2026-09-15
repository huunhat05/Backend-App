package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.ForgotPasswordRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.forgotPassword — FORGOT-01..06; CROSS-12.
 * FORGOT-07 (timing side-channel) is a design decision, not unit-testable meaningfully here —
 * see report.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplForgotPasswordTest {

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

    private ForgotPasswordRequest request(String email) {
        return ForgotPasswordRequest.builder().email(email).build();
    }

    // FORGOT-01: ACTIVE (password) account -> reset-OTP generated + mailed
    @Test
    @DisplayName("FORGOT-01: forgot-password for an ACTIVE account generates a reset OTP")
    void forgotPassword_activeAccount_generatesResetOtp() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL)).thenReturn("444444");

        authService.forgotPassword(request(EMAIL));

        verify(otpService).generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    // FORGOT-02: ACTIVE Google-created account -- treated identically, no special handling
    @Test
    @DisplayName("FORGOT-02: forgot-password works identically for a Google-created ACTIVE account")
    void forgotPassword_activeGoogleAccount_generatesResetOtpLikeAnyActiveAccount() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("random-hash")
                .status(AccountStatus.ACTIVE).googleId("google-sub").build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL)).thenReturn("555555");

        authService.forgotPassword(request(EMAIL));

        verify(otpService).generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);
    }

    // FORGOT-03/CROSS-12: unknown email -> silent no-op, no OTP, no mail (anti-enumeration)
    @Test
    @DisplayName("FORGOT-03: forgot-password for a non-existent email is a silent no-op")
    void forgotPassword_unknownEmail_silentNoOp() {
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        authService.forgotPassword(request(EMAIL));

        verify(otpService, never()).generateOtp(any(), any());
        verifyNoInteractions(eventPublisher);
    }

    // FORGOT-04/FORGOT-05: UNVERIFIED/LOCKED accounts -> silent no-op
    @ParameterizedTest(name = "FORGOT-04/05: status={0} is a silent no-op")
    @EnumSource(value = AccountStatus.class, names = {"UNVERIFIED", "LOCKED"})
    void forgotPassword_nonActiveAccount_silentNoOp(AccountStatus status) {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(status).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        authService.forgotPassword(request(EMAIL));

        verify(otpService, never()).generateOtp(any(), any());
        verifyNoInteractions(eventPublisher);
    }

    // VALID-04: email normalization
    @Test
    @DisplayName("forgot-password normalizes email (case/whitespace) before lookup")
    void forgotPassword_emailWithCaseAndWhitespace_normalizedBeforeLookup() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL)).thenReturn("666666");

        authService.forgotPassword(request(" User@Example.COM  "));

        verify(otpService).generateOtp(AuthService.OTP_TYPE_RESET_PASSWORD, EMAIL);
    }
}
