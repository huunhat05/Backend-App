package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.VerifyOtpRequest;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.verifyRegisterOtp — OTP-01,02,03,04,05,06,07,08; CROSS-10.
 * OtpService.verifyOtp bản thân được mock (behavior thật của nó đã test riêng trong
 * OtpServiceImplTest) — ở đây chỉ test phần AuthServiceImpl: tìm account, chặn theo status,
 * và cập nhật status khi verify thành công.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplVerifyOtpTest {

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

    private VerifyOtpRequest request(String otp) {
        return VerifyOtpRequest.builder().email(EMAIL).otp(otp).build();
    }

    // OTP-01: correct OTP -> account ACTIVE, emailVerifiedAt set
    @Test
    @DisplayName("OTP-01: verifying with the correct code activates an UNVERIFIED account")
    void verifyRegisterOtp_correctCode_activatesAccount() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.verifyRegisterOtp(request("123456"));

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getEmailVerifiedAt()).isNotNull();
        verify(otpService).verifyOtp(AuthService.OTP_TYPE_REGISTER, EMAIL, "123456");
    }

    // OTP-02: wrong OTP -> propagates OTP_INVALID, account unchanged
    @Test
    @DisplayName("OTP-02: wrong code propagates OTP_INVALID without changing account status")
    void verifyRegisterOtp_wrongCode_propagatesOtpInvalid() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        doThrow(new ApiException(ErrorCode.OTP_INVALID))
                .when(otpService).verifyOtp(AuthService.OTP_TYPE_REGISTER, EMAIL, "000000");

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("000000")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_INVALID);

        assertThat(account.getStatus()).isEqualTo(AccountStatus.UNVERIFIED);
        verify(accountRepository, never()).save(any());
    }

    // OTP-03/OTP-05: expired or reused OTP -> propagates OTP_EXPIRED
    @Test
    @DisplayName("OTP-03/05: expired or already-consumed OTP propagates OTP_EXPIRED")
    void verifyRegisterOtp_expiredOrReusedCode_propagatesOtpExpired() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        doThrow(new ApiException(ErrorCode.OTP_EXPIRED))
                .when(otpService).verifyOtp(AuthService.OTP_TYPE_REGISTER, EMAIL, "123456");

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("123456")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.OTP_EXPIRED);
    }

    // OTP-04: too many wrong attempts -> propagates TOO_MANY_REQUESTS
    @Test
    @DisplayName("OTP-04: exceeding max verify attempts propagates TOO_MANY_REQUESTS")
    void verifyRegisterOtp_tooManyAttempts_propagatesTooManyRequests() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        doThrow(new ApiException(ErrorCode.TOO_MANY_REQUESTS))
                .when(otpService).verifyOtp(eq(AuthService.OTP_TYPE_REGISTER), eq(EMAIL), any());

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("999999")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    // OTP-06: account already ACTIVE -> ACCOUNT_ALREADY_VERIFIED, OtpService never consulted
    @Test
    @DisplayName("OTP-06: verifying an already-ACTIVE account returns ACCOUNT_ALREADY_VERIFIED")
    void verifyRegisterOtp_accountAlreadyActive_throwsAccountAlreadyVerified() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("123456")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_ALREADY_VERIFIED);

        verify(otpService, never()).verifyOtp(any(), any(), any());
    }

    // OTP-07: account LOCKED -> ACCOUNT_LOCKED
    @Test
    @DisplayName("OTP-07: verifying a LOCKED account returns ACCOUNT_LOCKED")
    void verifyRegisterOtp_accountLocked_throwsAccountLocked() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.LOCKED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("123456")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);

        verify(otpService, never()).verifyOtp(any(), any(), any());
    }

    // OTP-08: no account for email -> ACCOUNT_NOT_FOUND (design decision: enumeration accepted, see report)
    @Test
    @DisplayName("OTP-08: verifying a non-existent email returns ACCOUNT_NOT_FOUND (accepted enumeration)")
    void verifyRegisterOtp_noAccountForEmail_throwsAccountNotFound() {
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verifyRegisterOtp(request("123456")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

        verify(otpService, never()).verifyOtp(any(), any(), any());
    }

    // VALID-04: email normalization applied consistently for verify-otp too
    @Test
    @DisplayName("verify-otp normalizes email (case/whitespace) before lookup")
    void verifyRegisterOtp_emailWithCaseAndWhitespace_normalizedBeforeLookup() {
        Account account = Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.verifyRegisterOtp(VerifyOtpRequest.builder().email("  USER@Example.com ").otp("123456").build());

        verify(otpService).verifyOtp(AuthService.OTP_TYPE_REGISTER, EMAIL, "123456");
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }
}
