package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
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
 * Unit test cho AuthServiceImpl.refresh — REFRESH-01,02,06,07,08; CROSS-15 (branch-logic half).
 * REFRESH-03/04/05 (multi-call stateful sequences) are covered with real collaborators in
 * RefreshTokenServiceImplTest and AuthServiceImplCrossFlowTest.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplRefreshTest {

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

    private RefreshTokenRequest request(String token) {
        return RefreshTokenRequest.builder().refreshToken(token).build();
    }

    // REFRESH-01: valid token, ACTIVE account -> new tokens
    @Test
    @DisplayName("REFRESH-01: valid rotation for an ACTIVE account returns a new token pair")
    void refresh_validTokenActiveAccount_returnsNewTokens() {
        UUID accountId = UUID.randomUUID();
        Account account = Account.builder().id(accountId).email("user@example.com").passwordHash("hash")
                .status(AccountStatus.ACTIVE).roles(Set.of(Role.builder().id(UUID.randomUUID()).name("USER").build()))
                .build();
        when(refreshTokenService.rotate("old-token"))
                .thenReturn(new RefreshTokenService.RotatedToken(accountId, "new-token"));
        when(accountRepository.findWithRolesById(accountId)).thenReturn(Optional.of(account));
        when(jwtService.generateAccessToken(account)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(300L);

        TokenResponse result = authService.refresh(request("old-token"));

        assertThat(result.getAccessToken()).isEqualTo("access-token");
        assertThat(result.getRefreshToken()).isEqualTo("new-token");
        verify(refreshTokenService, never()).revoke(any());
    }

    // REFRESH-02: unknown token -> rotate() itself throws TOKEN_INVALID, propagated as-is
    @Test
    @DisplayName("REFRESH-02: unknown/garbage token propagates TOKEN_INVALID")
    void refresh_unknownToken_propagatesTokenInvalid() {
        when(refreshTokenService.rotate("garbage")).thenThrow(new ApiException(ErrorCode.TOKEN_INVALID));

        assertThatThrownBy(() -> authService.refresh(request("garbage")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);

        verify(accountRepository, never()).findWithRolesById(any());
    }

    // REFRESH-06: account LOCKED since token issuance -> ACCOUNT_LOCKED, newly rotated token revoked (kill-switch)
    @Test
    @DisplayName("REFRESH-06: account LOCKED since issuance returns ACCOUNT_LOCKED and revokes the newly rotated token")
    void refresh_accountLockedSinceIssuance_throwsAccountLockedAndRevokesNewToken() {
        UUID accountId = UUID.randomUUID();
        Account account = Account.builder().id(accountId).email("user@example.com").passwordHash("hash")
                .status(AccountStatus.LOCKED).build();
        when(refreshTokenService.rotate("old-token"))
                .thenReturn(new RefreshTokenService.RotatedToken(accountId, "new-token"));
        when(accountRepository.findWithRolesById(accountId)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.refresh(request("old-token")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);

        verify(refreshTokenService).revoke("new-token");
    }

    // REFRESH-07: account deleted/not found -> ACCOUNT_NOT_FOUND, newly rotated token revoked
    @Test
    @DisplayName("REFRESH-07: account no longer exists returns ACCOUNT_NOT_FOUND and revokes the newly rotated token")
    void refresh_accountDeleted_throwsAccountNotFoundAndRevokesNewToken() {
        UUID accountId = UUID.randomUUID();
        when(refreshTokenService.rotate("old-token"))
                .thenReturn(new RefreshTokenService.RotatedToken(accountId, "new-token"));
        when(accountRepository.findWithRolesById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh(request("old-token")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

        verify(refreshTokenService).revoke("new-token");
    }

    // REFRESH-08: account UNVERIFIED (edge case) -> ACCOUNT_NOT_VERIFIED, newly rotated token revoked
    @Test
    @DisplayName("REFRESH-08: UNVERIFIED account returns ACCOUNT_NOT_VERIFIED and revokes the newly rotated token")
    void refresh_accountUnverified_throwsAccountNotVerifiedAndRevokesNewToken() {
        UUID accountId = UUID.randomUUID();
        Account account = Account.builder().id(accountId).email("user@example.com").passwordHash("hash")
                .status(AccountStatus.UNVERIFIED).build();
        when(refreshTokenService.rotate("old-token"))
                .thenReturn(new RefreshTokenService.RotatedToken(accountId, "new-token"));
        when(accountRepository.findWithRolesById(accountId)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> authService.refresh(request("old-token")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_NOT_VERIFIED);

        verify(refreshTokenService).revoke("new-token");
    }
}
