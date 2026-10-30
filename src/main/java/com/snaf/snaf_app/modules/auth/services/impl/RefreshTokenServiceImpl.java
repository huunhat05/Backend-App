package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.services.RefreshTokenService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Rotation and replay detection using the existing token, used-token, family and account keys. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final RedisSupported redis;

    // All family mutations share one Redis atomic boundary. This targets the configured standalone
    // Redis: the legacy keys do not share a Redis Cluster hash slot. Keep used markers unchanged.
    private static final String TOKEN_SCRIPT = """
            local op, nextHash, account, family = ARGV[1], ARGV[2], ARGV[3], ARGV[4]
            local ttl = tonumber(ARGV[5])
            local tokenPrefix, familyPrefix, accountPrefix = ARGV[6], ARGV[7], ARGV[8]
            local function parts(value)
                if not value then return nil, nil end
                local owner, id = string.match(value, '^([^:]+):([^:]+)$')
                if not owner or not string.match(owner,
                    '^%x%x%x%x%x%x%x%x%-%x%x%x%x%-%x%x%x%x%-%x%x%x%x%-%x%x%x%x%x%x%x%x%x%x%x%x$') then
                    return nil, nil
                end
                return owner, id
            end
            local function checkIndex(owner)
                local kind = redis.call('TYPE', accountPrefix .. owner).ok
                if kind ~= 'none' and kind ~= 'set' then
                    error('Invalid refresh token account index type')
                end
            end
            local function revokeFamily(id)
                local familyKey = familyPrefix .. id
                local active = redis.call('GET', familyKey)
                local owner = nil
                if active then
                    owner = parts(redis.call('GET', tokenPrefix .. active))
                    if owner then checkIndex(owner) end
                end
                if active then redis.call('DEL', tokenPrefix .. active) end
                redis.call('DEL', familyKey)
                if owner then redis.call('SREM', accountPrefix .. owner, id) end
            end
            if op == 'REVOKE_ALL' then
                checkIndex(account)
                local families = redis.call('SMEMBERS', accountPrefix .. account)
                local activeHashes = {}
                -- Preflight reads prevent malformed Redis types causing partial revocation.
                for _, id in ipairs(families) do
                    local active = redis.call('GET', familyPrefix .. id)
                    if active then table.insert(activeHashes, active) end
                end
                for _, active in ipairs(activeHashes) do redis.call('DEL', tokenPrefix .. active) end
                for _, id in ipairs(families) do redis.call('DEL', familyPrefix .. id) end
                redis.call('DEL', accountPrefix .. account)
                return 'OK'
            end
            if op ~= 'ISSUE' then
                local value = redis.call('GET', KEYS[1])
                account, family = parts(value)
                if not account then
                    family = redis.call('GET', KEYS[2])
                    if family then
                        revokeFamily(family)
                        if op == 'ROTATE' then return 'REUSED:' .. family end
                    end
                    if value then redis.call('DEL', KEYS[1]) end
                    return 'INVALID'
                end
                if op == 'REVOKE' then
                    checkIndex(account)
                    revokeFamily(family)
                    redis.call('DEL', KEYS[1])
                    redis.call('SREM', accountPrefix .. account, family)
                    return 'OK'
                end
                -- A deleted family cannot be recreated by an in-flight refresh.
                if redis.call('GET', familyPrefix .. family) ~= ARGV[9] then
                    redis.call('DEL', KEYS[1])
                    return 'INVALID'
                end
            end
            checkIndex(account)
            local nextKey = tokenPrefix .. nextHash
            if redis.call('EXISTS', nextKey) == 1 then error('Refresh token hash collision') end
            if op == 'ROTATE' then
                redis.call('DEL', KEYS[1])
                redis.call('SET', KEYS[2], family, 'EX', ttl)
            end
            redis.call('SET', nextKey, account .. ':' .. family, 'EX', ttl)
            redis.call('SET', familyPrefix .. family, nextHash, 'EX', ttl)
            redis.call('SADD', accountPrefix .. account, family)
            redis.call('EXPIRE', accountPrefix .. account, ttl)
            return 'OK:' .. account
            """;

    @Override
    public String issue(UUID accountId) {
        String token = newToken();
        String hash = sha256(token);
        String result = mutate("ISSUE", hash, hash, accountId.toString(), UUID.randomUUID().toString());
        if (!result.equals("OK:" + accountId)) throw new IllegalStateException("Refresh token issue failed");
        return token;
    }

    @Override
    public RotatedToken rotate(String rawToken) {
        String nextToken = newToken();
        String result = mutate("ROTATE", sha256(rawToken), sha256(nextToken), "", "");
        if (result.startsWith("REUSED:")) {
            log.warn("Refresh token reuse detected; revoked family {}", result.substring(7));
            throw new ApiException(ErrorCode.TOKEN_INVALID,
                    "Phát hiện refresh token bị dùng lại. Toàn bộ phiên liên quan đã bị thu hồi, vui lòng đăng nhập lại");
        }
        if (!result.startsWith("OK:")) {
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ hoặc đã hết hạn");
        }
        return new RotatedToken(UUID.fromString(result.substring(3)), nextToken);
    }

    @Override
    public Optional<UUID> peekAccountId(String rawToken) {
        String value = redis.get(RedisKeys.refreshTokenKey(sha256(rawToken)));
        if (value == null) return Optional.empty();
        String[] parts = value.split(":", -1);
        if (parts.length != 2) return Optional.empty();
        try {
            return Optional.of(UUID.fromString(parts[0]));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public void revoke(String rawToken) {
        mutate("REVOKE", sha256(rawToken), "", "", "");
    }

    @Override
    public void revokeAllForAccount(UUID accountId) {
        mutate("REVOKE_ALL", "", "", accountId.toString(), "");
    }

    private String mutate(String operation, String hash, String nextHash, String account, String family) {
        String result = redis.executeStringScript(TOKEN_SCRIPT,
                List.of(RedisKeys.refreshTokenKey(hash), RedisKeys.refreshTokenUsedKey(hash)),
                operation, nextHash, account, family, Long.toString(RedisKeys.TTL_REFRESH_TOKEN),
                RedisKeys.refreshTokenKey(""), RedisKeys.refreshTokenFamilyKey(""),
                RedisKeys.refreshTokenAccountKey(""), hash);
        // Transport failures never count as a successful logout or rotation.
        if (result == null) throw new IllegalStateException("Redis returned no refresh token transition result");
        return result;
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
