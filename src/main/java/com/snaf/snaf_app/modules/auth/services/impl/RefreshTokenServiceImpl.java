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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Refresh token rotation + reuse detection (token family) theo OAuth 2.0 Security BCP (RFC 9700).
 *
 * Cấu trúc Redis:
 * - refreshToken:&lt;hash&gt;        → "accountId:familyId"  (token đang sống)
 * - refreshToken:used:&lt;hash&gt;   → familyId             (token đã rotate, giữ lại để phát hiện replay)
 * - refreshToken:family:&lt;id&gt;   → hash token đang sống (mỗi family chỉ có đúng 1 token sống)
 *
 * Token "đã dùng" mà bị dùng lại → chắc chắn có 2 bên cùng giữ token (bị trộm)
 * → revoke cả family, cả 2 bên phải đăng nhập lại bằng password.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32; // 256 bit entropy
    private static final String VALUE_SEPARATOR = ":"; // UUID không chứa ':' nên dùng làm separator an toàn

    private final RedisSupported redis;

    @Override
    public String issue(UUID accountId) {
        // Login mới = family mới
        return issueInFamily(accountId.toString(), UUID.randomUUID().toString());
    }

    @Override
    public RotatedToken rotate(String rawToken) {
        String hash = sha256(rawToken);
        String value = redis.get(RedisKeys.refreshTokenKey(hash));

        if (value == null) {
            detectReuse(hash); // token "đã dùng" bị replay → revoke family + throw
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ hoặc đã hết hạn");
        }

        String[] parts = value.split(VALUE_SEPARATOR);
        if (parts.length != 2) {
            // Dữ liệu format cũ / hỏng → không tin, bắt đăng nhập lại
            redis.delete(RedisKeys.refreshTokenKey(hash));
            throw new ApiException(ErrorCode.TOKEN_INVALID, "Refresh token không hợp lệ hoặc đã hết hạn");
        }
        String accountId = parts[0];
        String familyId = parts[1];

        // Rotate: token cũ chuyển sang "đã dùng" (không xóa hẳn — giữ dấu vết để phát hiện replay)
        redis.delete(RedisKeys.refreshTokenKey(hash));
        redis.set(RedisKeys.refreshTokenUsedKey(hash), familyId, RedisKeys.TTL_REFRESH_TOKEN);

        String newToken = issueInFamily(accountId, familyId);
        return new RotatedToken(UUID.fromString(accountId), newToken);
    }

    @Override
    public java.util.Optional<UUID> peekAccountId(String rawToken) {
        String value = redis.get(RedisKeys.refreshTokenKey(sha256(rawToken)));
        if (value == null) {
            return java.util.Optional.empty();
        }
        String[] parts = value.split(VALUE_SEPARATOR);
        if (parts.length != 2) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(UUID.fromString(parts[0]));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    @Override
    public void revoke(String rawToken) {
        String hash = sha256(rawToken);
        String value = redis.get(RedisKeys.refreshTokenKey(hash));

        if (value != null) {
            String[] parts = value.split(VALUE_SEPARATOR);
            if (parts.length == 2) {
                revokeFamily(parts[1]); // logout = kết thúc cả phiên đăng nhập
                removeFamilyFromAccountIndex(parts[0], parts[1]);
            }
        }
        redis.delete(RedisKeys.refreshTokenKey(hash));
    }

    /**
     * Thu hồi toàn bộ family (mọi thiết bị) đang sống của 1 account — dùng khi reset-password
     * (B2/B3). Xem giới hạn "token phát hành trước khi tính năng này tồn tại" ở javadoc interface.
     */
    @Override
    public void revokeAllForAccount(UUID accountId) {
        String indexKey = RedisKeys.refreshTokenAccountKey(accountId.toString());
        Set<String> familyIds = redis.getSet(indexKey);
        if (familyIds != null) {
            for (String familyId : familyIds) {
                revokeFamily(familyId); // idempotent — family đã chết trước đó (vd đã logout) vẫn an toàn
            }
        }
        redis.delete(indexKey);
    }

    /** Sinh token mới trong family: lưu hash → "accountId:familyId", cập nhật token sống của family. */
    private String issueInFamily(String accountId, String familyId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = sha256(rawToken);

        // Chỉ lưu hash: lỡ Redis bị dump cũng không lộ token dùng được
        redis.set(RedisKeys.refreshTokenKey(hash), accountId + VALUE_SEPARATOR + familyId, RedisKeys.TTL_REFRESH_TOKEN);
        redis.set(RedisKeys.refreshTokenFamilyKey(familyId), hash, RedisKeys.TTL_REFRESH_TOKEN);
        addFamilyToAccountIndex(accountId, familyId);

        return rawToken;
    }

    /**
     * Ghi familyId vào chỉ mục {@code refreshToken:account:<accountId>} (dùng cho
     * revokeAllForAccount) — gọi ở CẢ issue() lẫn rotate() (cùng đi qua issueInFamily), TTL của
     * chỉ mục luôn được làm mới = TTL_REFRESH_TOKEN mỗi lần gọi. Không dùng thao tác set-cộng-dồn
     * nguyên tử của Redis thật (RedisSupported chỉ có setSet ghi đè toàn bộ) nên đọc-sửa-ghi lại —
     * chấp nhận được vì đây không phải đường găng bảo mật (chỉ ảnh hưởng tới việc revoke-all sau
     * này thấy family hay không, không ảnh hưởng gì tới rotate/reuse-detection).
     */
    private void addFamilyToAccountIndex(String accountId, String familyId) {
        String indexKey = RedisKeys.refreshTokenAccountKey(accountId);
        Set<String> current = redis.getSet(indexKey);
        Set<String> updated = current != null ? new LinkedHashSet<>(current) : new LinkedHashSet<>();
        updated.add(familyId);
        redis.setSet(indexKey, updated, RedisKeys.TTL_REFRESH_TOKEN);
    }

    /** Gỡ familyId khỏi chỉ mục account khi family đó bị revoke qua đường 1-token (logout). */
    private void removeFamilyFromAccountIndex(String accountId, String familyId) {
        String indexKey = RedisKeys.refreshTokenAccountKey(accountId);
        Set<String> current = redis.getSet(indexKey);
        if (current == null || !current.contains(familyId)) {
            return;
        }
        Set<String> updated = new LinkedHashSet<>(current);
        updated.remove(familyId);
        if (updated.isEmpty()) {
            redis.delete(indexKey);
        } else {
            redis.setSet(indexKey, updated, RedisKeys.TTL_REFRESH_TOKEN);
        }
    }

    /**
     * Token không còn sống — kiểm tra có phải token "đã dùng" bị replay không.
     * Nếu đúng → có 2 bên cùng giữ token (bị trộm) → revoke toàn bộ family.
     */
    private void detectReuse(String hash) {
        String familyId = redis.get(RedisKeys.refreshTokenUsedKey(hash));
        if (familyId == null) {
            return; // token chưa từng tồn tại / đã hết hạn tự nhiên — không phải replay
        }

        revokeFamily(familyId);
        log.warn("Phát hiện refresh token bị dùng lại — đã revoke toàn bộ family {}", familyId);
        throw new ApiException(ErrorCode.TOKEN_INVALID,
                "Phát hiện refresh token bị dùng lại. Toàn bộ phiên liên quan đã bị thu hồi, vui lòng đăng nhập lại");
    }

    /** Revoke cả family: xóa token đang sống + key family. */
    private void revokeFamily(String familyId) {
        String activeHash = redis.get(RedisKeys.refreshTokenFamilyKey(familyId));
        if (activeHash != null) {
            redis.delete(RedisKeys.refreshTokenKey(activeHash));
        }
        redis.delete(RedisKeys.refreshTokenFamilyKey(familyId));
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 luôn có sẵn trong JDK, không bao giờ xảy ra
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
