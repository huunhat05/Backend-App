package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.auth.repository.RoleRepository;
import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.GoogleTokenService;
import com.snaf.snaf_app.shared.infrastructure.security.JwtService;
import com.snaf.snaf_app.shared.infrastructure.security.TokenBlacklistService;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit test cho AuthServiceImpl.logout — LOGOUT-01,02,03,06; CROSS-16.
 * LOGOUT-04/05 (post-logout effects on /refresh and protected endpoints) are covered with real
 * collaborators in RefreshTokenServiceImplTest / TokenBlacklistServiceTest / AuthControllerTest.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplLogoutTest {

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

    private RefreshTokenRequest request(String token) {
        return RefreshTokenRequest.builder().refreshToken(token).build();
    }

    // LOGOUT-01: valid refresh token + Authorization header -> family revoked, access token blacklisted
    @Test
    @DisplayName("LOGOUT-01: logout revokes the refresh-token family and blacklists the access token")
    void logout_validTokenAndHeader_revokesRefreshTokenAndBlacklistsAccessToken() {
        authService.logout(request("refresh-token"), "Bearer access-token-value");

        verify(refreshTokenService).revoke("refresh-token");
        verify(tokenBlacklistService).blacklist("access-token-value");
    }

    // LOGOUT-02/CROSS-16: calling logout twice with the same token is idempotent at the
    // AuthServiceImpl level too -- revoke() is delegated and never throws here even the 2nd time
    // (RefreshTokenService.revoke() being idempotent is verified for real in RefreshTokenServiceImplTest).
    @Test
    @DisplayName("LOGOUT-02/CROSS-16: logging out twice does not throw")
    void logout_calledTwice_doesNotThrow() {
        authService.logout(request("refresh-token"), "Bearer access-token-value");
        authService.logout(request("refresh-token"), "Bearer access-token-value");

        verify(refreshTokenService, org.mockito.Mockito.times(2)).revoke("refresh-token");
    }

    // LOGOUT-03/B10: no Authorization header -> refresh token still revoked, blacklist skipped (by design)
    @Test
    @DisplayName("LOGOUT-03: missing Authorization header still revokes the refresh token but skips blacklisting")
    void logout_missingAuthorizationHeader_revokesRefreshTokenButSkipsBlacklist() {
        authService.logout(request("refresh-token"), null);

        verify(refreshTokenService).revoke("refresh-token");
        verify(tokenBlacklistService, never()).blacklist(org.mockito.ArgumentMatchers.anyString());
    }

    // LOGOUT-06: malformed/expired Authorization header value during logout -> blacklist attempt
    // caught and ignored, logout still "succeeds" (no exception propagates)
    @Test
    @DisplayName("LOGOUT-06: malformed/expired access token during logout is caught and ignored")
    void logout_malformedAccessToken_catchesAndIgnoresBlacklistFailure() {
        doThrow(new JwtException("malformed")).when(tokenBlacklistService).blacklist(eq("garbage-token"));

        authService.logout(request("refresh-token"), "Bearer garbage-token");

        verify(refreshTokenService).revoke("refresh-token");
    }

    // Non-"Bearer " prefixed header value is treated the same as missing -- blacklist skipped
    @Test
    @DisplayName("logout with a non-Bearer Authorization header skips blacklisting without throwing")
    void logout_nonBearerAuthorizationHeader_skipsBlacklist() {
        authService.logout(request("refresh-token"), "some-other-scheme token");

        verify(tokenBlacklistService, never()).blacklist(org.mockito.ArgumentMatchers.anyString());
    }
}
