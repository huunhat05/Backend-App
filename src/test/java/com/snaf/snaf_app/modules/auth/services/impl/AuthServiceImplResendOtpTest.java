package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.ResendOtpRequest;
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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.resendRegisterOtp — RESEND-01,03,05,06,07; CROSS-11.
 * RESEND-02/04 (live-OTP resend returns same code / no per-request cooldown, B4) are covered at
 * the OtpServiceImpl level (OtpServiceImplTest) since that's where the actual behavior lives.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplResendOtpTest {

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

    private ResendOtpRequest request(String email) {
        return ResendOtpRequest.builder().email(email).build();
    }

    // RESEND-01: UNVERIFIED account, no live OTP -> new OTP generated + mailed
    @Test
    @DisplayName("RESEND-01: resending for an UNVERIFIED account generates a new OTP")
    void resendRegisterOtp_unverifiedAccount_generatesOtp() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_REGISTER, EMAIL)).thenReturn("222222");

        authService.resendRegisterOtp(request(EMAIL));

        verify(otpService).generateOtp(AuthService.OTP_TYPE_REGISTER, EMAIL);
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    // RESEND-03: hourly cap hit -> propagates TOO_MANY_REQUESTS
    @Test
    @DisplayName("RESEND-03: hitting the hourly send cap propagates TOO_MANY_REQUESTS")
    void resendRegisterOtp_hourlyCapHit_propagatesTooManyRequests() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_REGISTER, EMAIL))
                .thenThrow(new ApiException(ErrorCode.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> authService.resendRegisterOtp(request(EMAIL)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // RESEND-05: account already ACTIVE -> ACCOUNT_ALREADY_VERIFIED (design decision: enumeration accepted)
    @Test
    @DisplayName("RESEND-05: resending for an already-ACTIVE account returns ACCOUNT_ALREADY_VERIFIED")
    void resendRegisterOtp_accountActive_throwsAccountAlreadyVerified() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.resendRegisterOtp(request(EMAIL)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_ALREADY_VERIFIED);

        verify(otpService, never()).generateOtp(any(), any());
    }

    // RESEND-06: unknown email -> ACCOUNT_NOT_FOUND (design decision: enumeration accepted, see report)
    @Test
    @DisplayName("RESEND-06: resending for a non-existent email returns ACCOUNT_NOT_FOUND (accepted enumeration)")
    void resendRegisterOtp_unknownEmail_throwsAccountNotFound() {
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.resendRegisterOtp(request(EMAIL)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

        verify(otpService, never()).generateOtp(any(), any());
    }

    // RESEND-07: LOCKED account -> ACCOUNT_LOCKED
    @Test
    @DisplayName("RESEND-07: resending for a LOCKED account returns ACCOUNT_LOCKED")
    void resendRegisterOtp_lockedAccount_throwsAccountLocked() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.LOCKED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.resendRegisterOtp(request(EMAIL)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);

        verify(otpService, never()).generateOtp(any(), any());
    }

    // VALID-04: email normalization
    @Test
    @DisplayName("resend-otp normalizes email (case/whitespace) before lookup")
    void resendRegisterOtp_emailWithCaseAndWhitespace_normalizedBeforeLookup() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(otpService.generateOtp(AuthService.OTP_TYPE_REGISTER, EMAIL)).thenReturn("333333");

        authService.resendRegisterOtp(request("  User@Example.COM "));

        verify(otpService).generateOtp(AuthService.OTP_TYPE_REGISTER, EMAIL);
    }
}
