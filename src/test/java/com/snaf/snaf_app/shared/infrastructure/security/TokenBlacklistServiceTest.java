package com.snaf.snaf_app.shared.infrastructure.security;

import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit test cho TokenBlacklistService: LOGOUT-04/CROSS-17 (access token bị blacklist sau logout
 * không còn dùng được). Dùng RedisSupported giả lập trong bộ nhớ + JwtService mock (không cần
 * ký JWT thật).
 */
@ExtendWith(MockitoExtension.class)
class TokenBlacklistServiceTest {

    @Mock
    private JwtService jwtService;

    private TokenBlacklistService tokenBlacklistService;

    @BeforeEach
    void setUp() {
        RedisSupported redis = InMemoryRedisSupportedFactory.create();
        tokenBlacklistService = new TokenBlacklistService(redis, jwtService);
    }

    // LOGOUT-01/LOGOUT-04: token blacklisted on logout is reported as blacklisted afterwards
    @Test
    @DisplayName("blacklist() then isBlacklisted() returns true for the same token")
    void blacklist_thenIsBlacklisted_returnsTrue() {
        String token = "access-token-abc";
        Claims claims = mock(Claims.class);
        when(claims.getExpiration()).thenReturn(new Date(System.currentTimeMillis() + 60_000));
        when(jwtService.parseAccessToken(token)).thenReturn(claims);

        tokenBlacklistService.blacklist(token);

        assertThat(tokenBlacklistService.isBlacklisted(token)).isTrue();
    }

    // A token never blacklisted is reported as not blacklisted
    @Test
    @DisplayName("isBlacklisted() returns false for a token that was never blacklisted")
    void isBlacklisted_neverBlacklistedToken_returnsFalse() {
        assertThat(tokenBlacklistService.isBlacklisted("some-other-token")).isFalse();
    }

    // Already-expired token: blacklist() no-ops (nothing left to revoke), does not throw
    @Test
    @DisplayName("blacklist() on an already-expired token no-ops instead of throwing")
    void blacklist_alreadyExpiredToken_noOps() {
        String token = "expired-token";
        Claims claims = mock(Claims.class);
        when(claims.getExpiration()).thenReturn(new Date(System.currentTimeMillis() - 1_000));
        when(jwtService.parseAccessToken(token)).thenReturn(claims);

        tokenBlacklistService.blacklist(token);

        assertThat(tokenBlacklistService.isBlacklisted(token)).isFalse();
    }

    // LOGOUT-06: malformed/invalid token during blacklist -- JwtService throws, caller (AuthServiceImpl)
    // is responsible for catching; TokenBlacklistService itself propagates.
    @Test
    @DisplayName("blacklist() propagates JwtException for a malformed token")
    void blacklist_malformedToken_propagatesJwtException() {
        when(jwtService.parseAccessToken("garbage")).thenThrow(new JwtException("bad token"));

        assertThatThrownBy(() -> tokenBlacklistService.blacklist("garbage"))
                .isInstanceOf(JwtException.class);
    }
}
