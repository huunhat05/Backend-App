package com.snaf.snaf_app.modules.auth.services.impl;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.snaf.snaf_app.modules.auth.dto.request.AttributionRequest;
import com.snaf.snaf_app.modules.auth.dto.request.GoogleLoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import com.snaf.snaf_app.modules.auth.dto.request.RegisterRequest;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.modules.campaign.services.CampaignAttributionService;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Attribution khi đăng ký: chỉ áp dụng cho account TẠO MỚI và không bao giờ làm hỏng đăng ký. */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplAttributionTest {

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
    @Mock private CampaignAttributionService campaignAttributionService;
    @Mock private MaintenanceState maintenanceState;

    @InjectMocks
    private AuthServiceImpl authService;

    private final AttributionRequest attribution =
            AttributionRequest.builder().source("facebook").campaign("tet-sale").build();

    private RegisterRequest registerRequest() {
        return RegisterRequest.builder().email("new@user.com").password("Abcdef12").attribution(attribution).build();
    }

    private GoogleIdToken.Payload payload(String email) {
        GoogleIdToken.Payload p = new GoogleIdToken.Payload();
        p.setEmail(email);
        p.setSubject("gid-1");
        p.setEmailVerified(true);
        return p;
    }

    private void stubNewAccountSave() {
        when(roleRepository.findByName("USER")).thenReturn(Optional.of(Role.builder().id(UUID.randomUUID()).name("USER").build()));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void register_newAccount_appliesAttribution() {
        when(accountRepository.findByEmail("new@user.com")).thenReturn(Optional.empty());
        stubNewAccountSave();

        authService.register(registerRequest());

        verify(campaignAttributionService).apply(any(Account.class), eq(attribution));
    }

    @Test
    void register_attributionFailure_doesNotFailSignUp() {
        when(accountRepository.findByEmail("new@user.com")).thenReturn(Optional.empty());
        stubNewAccountSave();
        doThrow(new RuntimeException("boom")).when(campaignAttributionService).apply(any(), any());

        assertThatCode(() -> authService.register(registerRequest())).doesNotThrowAnyException();
        verify(accountRepository).saveAndFlush(any(Account.class));
    }

    @Test
    void register_existingUnverifiedAccount_ignoresAttribution() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("new@user.com").passwordHash("old")
                .status(AccountStatus.UNVERIFIED).build();
        when(accountRepository.findByEmail("new@user.com")).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");

        authService.register(registerRequest());

        verify(campaignAttributionService, never()).apply(any(), any());
    }

    @Test
    void googleLogin_existingAccount_doesNotUseCreateTimeApply_butUsesLoginAttribution() {
        Account existing = Account.builder().id(UUID.randomUUID()).email("old@user.com").passwordHash("h")
                .status(AccountStatus.ACTIVE).googleId("gid-1").roles(Set.of()).build();
        when(googleTokenService.verify("tok")).thenReturn(payload("old@user.com"));
        when(accountRepository.findWithRolesByEmail("old@user.com")).thenReturn(Optional.of(existing));
        when(jwtService.generateAccessToken(any())).thenReturn("a");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(any())).thenReturn("r");

        authService.loginWithGoogle(GoogleLoginRequest.builder().idToken("tok").attribution(attribution).build());

        verify(campaignAttributionService, never()).apply(any(), any());
        verify(campaignAttributionService).applyOnLogin(existing, attribution);
    }

    // ── Attribution khi đăng nhập account cũ ──

    private Account activeOldAccount() {
        return Account.builder().id(UUID.randomUUID()).email("old@user.com").passwordHash("h")
                .status(AccountStatus.ACTIVE).googleId("gid-1").roles(Set.of()).build();
    }

    private void stubEmailLogin(Account account) {
        when(maintenanceState.current()).thenReturn(MaintenanceState.Snapshot.OFF);
        when(accountRepository.findWithRolesByEmail("old@user.com")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("pw", "h")).thenReturn(true);
        when(jwtService.generateAccessToken(any())).thenReturn("a");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(any())).thenReturn("r");
    }

    private LoginRequest loginRequest() {
        return LoginRequest.builder().email("old@user.com").password("pw").attribution(attribution).build();
    }

    @Test
    void emailLogin_attributionResolved_savesAccount() {
        Account account = activeOldAccount();
        stubEmailLogin(account);
        when(campaignAttributionService.applyOnLogin(account, attribution)).thenReturn(true);

        authService.login(loginRequest());

        verify(accountRepository).save(account);
    }

    @Test
    void emailLogin_nothingResolved_doesNotSave() {
        Account account = activeOldAccount();
        stubEmailLogin(account);
        when(campaignAttributionService.applyOnLogin(account, attribution)).thenReturn(false);

        authService.login(loginRequest());

        verify(accountRepository, never()).save(any());
    }

    @Test
    void emailLogin_attributionThrows_loginStillSucceeds() {
        Account account = activeOldAccount();
        stubEmailLogin(account);
        when(campaignAttributionService.applyOnLogin(any(), any())).thenThrow(new RuntimeException("boom"));

        assertThatCode(() -> authService.login(loginRequest())).doesNotThrowAnyException();
    }

    @Test
    void emailLogin_saveThrows_loginStillSucceeds() {
        Account account = activeOldAccount();
        stubEmailLogin(account);
        when(campaignAttributionService.applyOnLogin(account, attribution)).thenReturn(true);
        when(accountRepository.save(any(Account.class))).thenThrow(new RuntimeException("db"));

        assertThatCode(() -> authService.login(loginRequest())).doesNotThrowAnyException();
    }

    @Test
    void googleLogin_existingAccount_attributionThrows_loginStillSucceeds() {
        Account existing = activeOldAccount();
        when(googleTokenService.verify("tok")).thenReturn(payload("old@user.com"));
        when(accountRepository.findWithRolesByEmail("old@user.com")).thenReturn(Optional.of(existing));
        when(campaignAttributionService.applyOnLogin(any(), any())).thenThrow(new RuntimeException("boom"));
        when(jwtService.generateAccessToken(any())).thenReturn("a");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(any())).thenReturn("r");

        assertThatCode(() -> authService.loginWithGoogle(
                GoogleLoginRequest.builder().idToken("tok").attribution(attribution).build())).doesNotThrowAnyException();
    }

    @Test
    void googleLogin_newAccount_appliesAttribution() {
        when(googleTokenService.verify("tok")).thenReturn(payload("fresh@user.com"));
        when(accountRepository.findWithRolesByEmail("fresh@user.com")).thenReturn(Optional.empty());
        when(accountRepository.findByGoogleId("gid-1")).thenReturn(Optional.empty());
        stubNewAccountSave();
        when(jwtService.generateAccessToken(any())).thenReturn("a");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(any())).thenReturn("r");

        authService.loginWithGoogle(GoogleLoginRequest.builder().idToken("tok").attribution(attribution).build());

        verify(campaignAttributionService).apply(any(Account.class), eq(attribution));
    }
}
