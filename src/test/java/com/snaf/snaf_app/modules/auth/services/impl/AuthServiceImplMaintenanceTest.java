package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.entity.Role;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit test luật bảo trì trong AuthServiceImpl: login / refresh / getCurrentUser (admin vs user thường). */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplMaintenanceTest {

    @Mock private AccountRepository accountRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private LoginAttemptService loginAttemptService;
    @Mock private MaintenanceState maintenanceState;

    @InjectMocks
    private AuthServiceImpl authService;

    private static final String EMAIL = "who@example.com";

    private Account account(String role) {
        return Account.builder().id(UUID.randomUUID()).email(EMAIL).passwordHash("hash")
                .status(AccountStatus.ACTIVE)
                .roles(Set.of(Role.builder().id(UUID.randomUUID()).name(role).build()))
                .build();
    }

    private void maintenance(boolean active, boolean allowLogin, String message) {
        when(maintenanceState.current()).thenReturn(new MaintenanceState.Snapshot(active, allowLogin, message));
    }

    private void stubLogin(Account account) {
        when(accountRepository.findWithRolesByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
    }

    private void stubTokens(Account account) {
        when(jwtService.generateAccessToken(account)).thenReturn("access");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);
        when(refreshTokenService.issue(account.getId())).thenReturn("refresh");
    }

    private LoginRequest login() {
        return LoginRequest.builder().email(EMAIL).password("pw").build();
    }

    @Test
    @DisplayName("login: bảo trì BẬT + user thường → 503 MAINTENANCE kèm message Flagsmith, không cấp token")
    void login_normalUser_rejectedDuringMaintenance() {
        stubLogin(account("USER"));
        maintenance(true, false, "Bảo trì đến 5h");

        assertThatThrownBy(() -> authService.login(login()))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.MAINTENANCE);
                    assertThat(ex.getMessage()).isEqualTo("Bảo trì đến 5h");
                });
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    @DisplayName("login: bảo trì BẬT, không có message → dùng message mặc định của ErrorCode")
    void login_normalUser_defaultMessage() {
        stubLogin(account("USER"));
        maintenance(true, false, null);

        assertThatThrownBy(() -> authService.login(login()))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.MAINTENANCE);
                    assertThat(ex.getMessage()).isEqualTo(ErrorCode.MAINTENANCE.getMessage());
                });
    }

    @Test
    @DisplayName("login: bảo trì BẬT + ADMIN → đăng nhập được")
    void login_admin_allowedDuringMaintenance() {
        Account admin = account("ADMIN");
        stubLogin(admin);
        stubTokens(admin);
        maintenance(true, false, "x");

        TokenResponse tokens = authService.login(login());
        assertThat(tokens.getAccessToken()).isEqualTo("access");
    }

    @Test
    @DisplayName("login: bảo trì BẬT + allow_login=true → user thường đăng nhập được")
    void login_normalUser_allowedWhenAllowLogin() {
        Account user = account("USER");
        stubLogin(user);
        stubTokens(user);
        maintenance(true, true, "x");

        assertThat(authService.login(login()).getRefreshToken()).isEqualTo("refresh");
    }

    @Test
    @DisplayName("login: bảo trì TẮT → không ảnh hưởng user thường")
    void login_normalUser_unaffectedWhenOff() {
        Account user = account("USER");
        stubLogin(user);
        stubTokens(user);
        maintenance(false, false, null);

        assertThat(authService.login(login()).getAccessToken()).isEqualTo("access");
    }

    @Test
    @DisplayName("refresh: bảo trì BẬT + user thường → 503 MAINTENANCE, KHÔNG rotate, không revoke (phiên còn sống)")
    void refresh_normalUser_rejectedDuringMaintenance() {
        Account user = account("USER");
        when(refreshTokenService.peekAccountId("old")).thenReturn(Optional.of(user.getId()));
        when(accountRepository.findWithRolesById(user.getId())).thenReturn(Optional.of(user));
        maintenance(true, true, "x"); // allow_login KHÔNG mở refresh (giữ nguyên hành vi cũ)

        assertThatThrownBy(() -> authService.refresh(RefreshTokenRequest.builder().refreshToken("old").build()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.MAINTENANCE));
        verify(refreshTokenService, org.mockito.Mockito.never()).rotate(org.mockito.ArgumentMatchers.anyString());
        verify(refreshTokenService, org.mockito.Mockito.never()).revoke(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    @DisplayName("refresh: bảo trì BẬT + ADMIN → refresh được")
    void refresh_admin_allowedDuringMaintenance() {
        Account admin = account("ADMIN");
        when(refreshTokenService.peekAccountId("old")).thenReturn(Optional.of(admin.getId()));
        when(refreshTokenService.rotate("old")).thenReturn(new RefreshTokenService.RotatedToken(admin.getId(), "new"));
        when(accountRepository.findWithRolesById(admin.getId())).thenReturn(Optional.of(admin));
        when(jwtService.generateAccessToken(admin)).thenReturn("access");
        maintenance(true, false, null);

        TokenResponse tokens = authService.refresh(RefreshTokenRequest.builder().refreshToken("old").build());
        assertThat(tokens.getRefreshToken()).isEqualTo("new");
    }

    @Test
    @DisplayName("refresh: bảo trì BẬT + token lạ (peek rỗng) → đi tiếp vào rotate, giữ nguyên lỗi cũ")
    void refresh_unknownToken_fallsThroughToRotate() {
        when(refreshTokenService.peekAccountId("bad")).thenReturn(Optional.empty());
        when(refreshTokenService.rotate("bad")).thenThrow(new ApiException(ErrorCode.TOKEN_INVALID));
        maintenance(true, false, null);

        assertThatThrownBy(() -> authService.refresh(RefreshTokenRequest.builder().refreshToken("bad").build()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TOKEN_INVALID));
    }

    @Test
    @DisplayName("me: bảo trì BẬT → user thường 503, ADMIN lấy được; bảo trì TẮT → user thường lấy được")
    void me_adminOnlyDuringMaintenance() {
        Account user = account("USER");
        Account admin = account("ADMIN");
        when(accountRepository.findWithRolesById(user.getId())).thenReturn(Optional.of(user));
        when(accountRepository.findWithRolesById(admin.getId())).thenReturn(Optional.of(admin));

        when(maintenanceState.current()).thenReturn(new MaintenanceState.Snapshot(true, false, null));
        assertThatThrownBy(() -> authService.getCurrentUser(user.getId()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.MAINTENANCE));
        assertThat(authService.getCurrentUser(admin.getId()).getRoles()).containsExactly("ADMIN");

        when(maintenanceState.current()).thenReturn(MaintenanceState.Snapshot.OFF);
        assertThat(authService.getCurrentUser(user.getId()).getEmail()).isEqualTo(EMAIL);
    }
}
