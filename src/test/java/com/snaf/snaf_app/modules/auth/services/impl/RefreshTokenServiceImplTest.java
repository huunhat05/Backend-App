package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cho RefreshTokenServiceImpl (rotation + reuse detection), dùng RedisSupported
 * giả lập trong bộ nhớ để chạy được chuỗi nhiều lần gọi thật (issue -> rotate -> rotate lại
 * token cũ) mà không cần Redis thật.
 */
class RefreshTokenServiceImplTest {

    private RefreshTokenServiceImpl refreshTokenService;
    private UUID accountId;

    @BeforeEach
    void setUp() {
        RedisSupported redis = InMemoryRedisSupportedFactory.create();
        refreshTokenService = new RefreshTokenServiceImpl(redis);
        accountId = UUID.randomUUID();
    }

    // REFRESH-01: valid live token rotates to a new token, same account
    @Test
    @DisplayName("REFRESH-01: rotate a freshly issued token returns a new token for the same account")
    void rotate_freshlyIssuedToken_returnsNewTokenForSameAccount() {
        String token = refreshTokenService.issue(accountId);

        RefreshTokenService.RotatedToken rotated = refreshTokenService.rotate(token);

        assertThat(rotated.accountId()).isEqualTo(accountId);
        assertThat(rotated.newToken()).isNotBlank().isNotEqualTo(token);
    }

    @Test
    void peekAccountId_returnsOwnerWithoutConsumingToken() {
        String token = refreshTokenService.issue(accountId);

        assertThat(refreshTokenService.peekAccountId(token)).contains(accountId);
        // Vẫn rotate được bình thường sau khi peek → peek không tiêu thụ token
        assertThat(refreshTokenService.rotate(token).accountId()).isEqualTo(accountId);
    }

    @Test
    void peekAccountId_unknownOrUsedToken_isEmpty() {
        String token = refreshTokenService.issue(accountId);
        refreshTokenService.rotate(token);

        assertThat(refreshTokenService.peekAccountId(token)).isEmpty();
        assertThat(refreshTokenService.peekAccountId("never-issued")).isEmpty();
    }

    // REFRESH-02: unknown/garbage token -> TOKEN_INVALID
    @Test
    @DisplayName("REFRESH-02: unknown token throws TOKEN_INVALID")
    void rotate_unknownToken_throwsTokenInvalid() {
        assertThatThrownBy(() -> refreshTokenService.rotate("never-issued-garbage-token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // REFRESH-03: replay of an already-rotated (used) token is detected and revokes the whole
    // family -- the legitimately rotated token also stops working.
    @Test
    @DisplayName("REFRESH-03: reusing an already-rotated token revokes the whole family (reuse detection)")
    void rotate_reuseOfAlreadyRotatedToken_revokesWholeFamily() {
        String original = refreshTokenService.issue(accountId);
        RefreshTokenService.RotatedToken first = refreshTokenService.rotate(original);

        // Replay the OLD (already-used) token -> detected as theft
        assertThatThrownBy(() -> refreshTokenService.rotate(original))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);

        // The legitimately-rotated new token is now also dead (whole family revoked)
        assertThatThrownBy(() -> refreshTokenService.rotate(first.newToken()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // REFRESH-04 / LOGOUT-05: token revoked via logout can no longer be rotated
    @Test
    @DisplayName("REFRESH-04: revoked (logged-out) token throws TOKEN_INVALID on rotate")
    void rotate_revokedToken_throwsTokenInvalid() {
        String token = refreshTokenService.issue(accountId);

        refreshTokenService.revoke(token);

        assertThatThrownBy(() -> refreshTokenService.rotate(token))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // LOGOUT-02 / CROSS-16: revoke is idempotent -- calling it twice never throws
    @Test
    @DisplayName("LOGOUT-02: revoke is idempotent, calling it twice does not throw")
    void revoke_calledTwice_isIdempotent() {
        String token = refreshTokenService.issue(accountId);

        refreshTokenService.revoke(token);
        refreshTokenService.revoke(token); // no throw

        assertThatThrownBy(() -> refreshTokenService.rotate(token))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // revoke() on a token that was never issued must not throw (idempotent from the start)
    @Test
    @DisplayName("revoke() on a never-issued token does not throw")
    void revoke_neverIssuedToken_doesNotThrow() {
        refreshTokenService.revoke("some-token-that-never-existed");
    }

    // Two independent logins (two families) for the same account -- rotating/revoking one
    // family does not affect the other.
    @Test
    @DisplayName("Two independent login families for the same account are isolated from each other")
    void issue_twoSeparateLogins_areIndependentFamilies() {
        String tokenA = refreshTokenService.issue(accountId);
        String tokenB = refreshTokenService.issue(accountId);

        refreshTokenService.revoke(tokenA);

        // family B still rotates fine
        RefreshTokenService.RotatedToken rotatedB = refreshTokenService.rotate(tokenB);
        assertThat(rotatedB.accountId()).isEqualTo(accountId);

        assertThatThrownBy(() -> refreshTokenService.rotate(tokenA))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // ── revokeAllForAccount (B2/B3) — account→family index maintenance ────────

    // Basic case: 1 session issued, revokeAllForAccount kills it.
    @Test
    @DisplayName("revokeAllForAccount: a single issued session is revoked")
    void revokeAllForAccount_singleSession_isRevoked() {
        String token = refreshTokenService.issue(accountId);

        refreshTokenService.revokeAllForAccount(accountId);

        assertThatThrownBy(() -> refreshTokenService.rotate(token))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // Multiple sessions (multiple devices/logins) for the same account -- ALL must die, not just one.
    @Test
    @DisplayName("revokeAllForAccount: every session (family) for the account is revoked, not just one")
    void revokeAllForAccount_multipleSessions_allRevoked() {
        String tokenA = refreshTokenService.issue(accountId);
        String tokenB = refreshTokenService.issue(accountId);
        String tokenC = refreshTokenService.issue(accountId);

        refreshTokenService.revokeAllForAccount(accountId);

        assertThatThrownBy(() -> refreshTokenService.rotate(tokenA)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> refreshTokenService.rotate(tokenB)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> refreshTokenService.rotate(tokenC)).isInstanceOf(ApiException.class);
    }

    // A family kept alive via rotation (not just the original issue) must still be tracked in
    // the account index and get revoked too.
    @Test
    @DisplayName("revokeAllForAccount: a rotated (renewed) family is still tracked and revoked")
    void revokeAllForAccount_rotatedFamily_stillRevoked() {
        String original = refreshTokenService.issue(accountId);
        RefreshTokenService.RotatedToken rotated = refreshTokenService.rotate(original);

        refreshTokenService.revokeAllForAccount(accountId);

        assertThatThrownBy(() -> refreshTokenService.rotate(rotated.newToken()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    // Isolation: revoking account X's sessions must not touch account Y's sessions.
    @Test
    @DisplayName("revokeAllForAccount: does not affect a different account's sessions")
    void revokeAllForAccount_doesNotAffectOtherAccounts() {
        UUID otherAccountId = UUID.randomUUID();
        String myToken = refreshTokenService.issue(accountId);
        String otherToken = refreshTokenService.issue(otherAccountId);

        refreshTokenService.revokeAllForAccount(accountId);

        assertThatThrownBy(() -> refreshTokenService.rotate(myToken)).isInstanceOf(ApiException.class);

        RefreshTokenService.RotatedToken stillAlive = refreshTokenService.rotate(otherToken);
        assertThat(stillAlive.accountId()).isEqualTo(otherAccountId);
    }

    // Idempotent: an account with no sessions at all must not throw.
    @Test
    @DisplayName("revokeAllForAccount: no-op (does not throw) for an account with no sessions")
    void revokeAllForAccount_noSessions_doesNotThrow() {
        refreshTokenService.revokeAllForAccount(UUID.randomUUID());
    }

    // A session revoked individually (logout, revoke(rawToken)) is removed from the account
    // index too -- revokeAllForAccount afterwards must not error out trying to re-revoke it.
    @Test
    @DisplayName("revokeAllForAccount: a session already revoked via revoke(rawToken) is safely skipped")
    void revokeAllForAccount_afterIndividualRevoke_doesNotThrow() {
        String tokenA = refreshTokenService.issue(accountId);
        String tokenB = refreshTokenService.issue(accountId);

        refreshTokenService.revoke(tokenA); // logout on device A

        refreshTokenService.revokeAllForAccount(accountId); // e.g. reset-password afterwards

        assertThatThrownBy(() -> refreshTokenService.rotate(tokenB)).isInstanceOf(ApiException.class);
    }
}
