package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.services.LoginAttemptService;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginAttemptServiceImpl implements LoginAttemptService {

    private final RedisSupported redis;

    @Value("${app.login-throttle.max-attempts:5}")
    private long maxAttempts;

    @Value("${app.login-throttle.window-seconds:900}")
    private long windowSeconds;

    @Override
    public boolean isBlocked(String email) {
        return redis.getCounter(RedisKeys.loginAttemptKey(normalize(email))) >= maxAttempts;
    }

    @Override
    public void recordFailure(String email) {
        // increment tự set TTL = windowSeconds khi counter mới tạo (giống pattern otpRateLimitKey);
        // các lần fail tiếp theo trong cùng cửa sổ không gia hạn thêm TTL — cửa sổ trượt cố định
        // 15 phút kể từ lần fail ĐẦU TIÊN, không phải "15 phút kể từ lần fail cuối".
        redis.increment(RedisKeys.loginAttemptKey(normalize(email)), windowSeconds);
    }

    @Override
    public void resetOnSuccess(String email) {
        redis.delete(RedisKeys.loginAttemptKey(normalize(email)));
    }

    // Phòng hờ (chốt an toàn) — AuthServiceImpl luôn truyền email đã trim/lowercase sẵn,
    // giống mọi Redis key khác trong module này (xem RedisKeys.otpCodeKey/otpRateLimitKey).
    private String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
