package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.RegisterRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho AuthServiceImpl.register — REG-01..13, CROSS-01..03, B8/B12. Toàn bộ dependency
 * mock (Mockito thuần), không cần DB/Redis thật.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplRegisterTest {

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

    private RegisterRequest.RegisterRequestBuilder baseRequest;

    @BeforeEach
    void setUp() {
        baseRequest = RegisterRequest.builder()
                .email("new.user@example.com")
                .password("password123");
    }

    private Role userRole() {
        return Role.builder().id(UUID.randomUUID()).name("USER").build();
    }

    // REG-01: brand new email -> account created UNVERIFIED, OTP generated + mail event published
    @Test
    @DisplayName("REG-01: registering a brand-new email creates an UNVERIFIED account and sends an OTP")
    void register_newEmail_createsUnverifiedAccountAndSendsOtp() {
        RegisterRequest request = baseRequest.build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode("password123")).thenReturn("encoded-hash");
        // B8: account mới được insert bằng saveAndFlush (không phải save) — xem javadoc register().
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        when(otpService.generateOtp(eq(AuthService.OTP_TYPE_REGISTER), eq("new.user@example.com")))
                .thenReturn("123456");

        authService.register(request);

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(captor.capture());
        Account saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("new.user@example.com");
        assertThat(saved.getStatus()).isEqualTo(AccountStatus.UNVERIFIED);
        assertThat(saved.getPasswordHash()).isEqualTo("encoded-hash");
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    // REG-02: existing ACTIVE (password-based) account -> 409 account_exists, no mutation
    @Test
    @DisplayName("REG-02: registering an existing ACTIVE account returns ACCOUNT_EXISTS, no DB/Redis mutation")
    void register_existingActiveAccount_throwsAccountExistsWithoutMutation() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("new.user@example.com")
                .passwordHash("hash").status(AccountStatus.ACTIVE).build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_EXISTS);

        verify(accountRepository, never()).save(any());
        verify(otpService, never()).generateOtp(any(), any());
    }

    // REG-03: existing ACTIVE Google-created account (has googleId) -> same 409, origin not distinguished
    @Test
    @DisplayName("REG-03: registering an existing ACTIVE Google-created account also returns ACCOUNT_EXISTS")
    void register_existingActiveGoogleAccount_throwsAccountExists() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("new.user@example.com")
                .passwordHash("random-hash").status(AccountStatus.ACTIVE).googleId("google-sub").build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_EXISTS);
    }

    // REG-04: existing UNVERIFIED account -> password overwritten, new OTP sent, status stays UNVERIFIED
    @Test
    @DisplayName("REG-04: re-registering an UNVERIFIED account overwrites its password and resends the OTP")
    void register_existingUnverifiedAccount_overwritesPasswordAndResendsOtp() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("new.user@example.com")
                .passwordHash("old-hash").status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode("newpassword1")).thenReturn("new-encoded-hash");
        when(accountRepository.save(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        when(otpService.generateOtp(eq(AuthService.OTP_TYPE_REGISTER), eq("new.user@example.com")))
                .thenReturn("654321");

        authService.register(baseRequest.password("newpassword1").build());

        assertThat(existing.getPasswordHash()).isEqualTo("new-encoded-hash");
        assertThat(existing.getStatus()).isEqualTo(AccountStatus.UNVERIFIED);
        verify(otpService).generateOtp(AuthService.OTP_TYPE_REGISTER, "new.user@example.com");
        verify(roleRepository, never()).findByName(any());
    }

    // REG-05/B12 — FIXED: existing LOCKED account now returns 403 account_locked (previously fell
    // into the same "!= UNVERIFIED" branch as ACTIVE and returned 409 account_exists). No longer
    // tagged known-bug.
    @Test
    @DisplayName("B12/REG-05: re-registering a LOCKED account returns ACCOUNT_LOCKED, not ACCOUNT_EXISTS")
    void register_existingLockedAccount_shouldReturnAccountLockedNotAccountExists() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("new.user@example.com")
                .passwordHash("hash").status(AccountStatus.LOCKED).build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
    }

    // REG-09: email normalization -- case/whitespace variants resolve to the same lookup key
    @Test
    @DisplayName("REG-09: email is trimmed and lowercased before lookup and save")
    void register_emailWithMixedCaseAndWhitespace_normalizedBeforeLookupAndSave() {
        RegisterRequest request = RegisterRequest.builder()
                .email("  Foo@Bar.COM ")
                .password("password123")
                .build();
        when(accountRepository.findByEmail("foo@bar.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        when(otpService.generateOtp(any(), any())).thenReturn("111111");

        authService.register(request);

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("foo@bar.com");
        verify(otpService).generateOtp(AuthService.OTP_TYPE_REGISTER, "foo@bar.com");
    }

    // GOOGLE-13 analog for register: role USER not seeded -> fails loud with INTERNAL_SERVER_ERROR, not silent NPE
    @Test
    @DisplayName("register() fails loudly with INTERNAL_SERVER_ERROR when role USER is not seeded")
    void register_roleUserNotSeeded_throwsInternalServerError() {
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR);

        verify(accountRepository, never()).save(any());
    }

    // REG-10/B8 — FIXED: unique-index race on the insert now surfaces as a clean 409, not raw 500.
    // register() uses saveAndFlush (so the DataIntegrityViolationException happens synchronously,
    // inside the try) and catches it, mapping to ACCOUNT_EXISTS. No longer tagged known-bug.
    @Test
    @DisplayName("B8/REG-10: a unique-index race on insert surfaces as ACCOUNT_EXISTS, not a raw DB exception")
    void register_uniqueIndexRaceOnSave_shouldSurfaceAsAccountExistsNotRawException() {
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint uq_accounts_email"));

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_EXISTS);
    }

    // REG-11: fullName/dob/gender omitted -> saved as null, no validation error at the service level
    @Test
    @DisplayName("REG-11: optional profile fields omitted are saved as null")
    void register_optionalFieldsOmitted_savedAsNull() {
        RegisterRequest request = RegisterRequest.builder().email("new.user@example.com").password("password123").build();
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        when(otpService.generateOtp(any(), any())).thenReturn("111111");

        authService.register(request);

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getFullName()).isNull();
        assertThat(captor.getValue().getDob()).isNull();
        assertThat(captor.getValue().getGender()).isNull();
    }

    // OTP rate-limit surfaces as an error from register() too (delegated to OtpService)
    @Test
    @DisplayName("register() propagates TOO_MANY_REQUESTS when the OTP send rate limit is hit")
    void register_otpRateLimitHit_propagatesTooManyRequests() {
        when(accountRepository.findByEmail("new.user@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(userRole()));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
        when(otpService.generateOtp(any(), any())).thenThrow(new ApiException(ErrorCode.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> authService.register(baseRequest.build()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }
}
