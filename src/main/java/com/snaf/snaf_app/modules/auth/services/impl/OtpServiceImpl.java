package com.snaf.snaf_app.modules.auth.services.impl;

import com.snaf.snaf_app.modules.auth.services.OtpService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;

@Service
@RequiredArgsConstructor
public class OtpServiceImpl implements OtpService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RedisSupported redis;

    @Value("${app.otp.length:6}")
    private int otpLength;

    @Value("${app.otp.max-sends-per-hour:5}")
    private long maxSendsPerHour;

    @Value("${app.otp.max-verify-attempts:5}")
    private long maxVerifyAttempts;

    // B4: cooldown ngắn giữa 2 lần gửi OTP liên tiếp (email/register/resend-otp/forgot-password
    // đều dùng chung generateOtp), độc lập với giới hạn theo giờ ở trên — chặn 5 email dồn dập
    // trong vài giây mà vẫn chưa chạm giới hạn theo giờ.
    @Value("${app.otp.resend-cooldown-seconds:60}")
    private long resendCooldownSeconds;

    @Override
    public String generateOtp(String type, String email) {
        String cooldownKey = RedisKeys.otpCooldownKey(type, email);

        // 0. Cooldown: chặn gọi lại ngay lập tức (kể cả khi OTP cũ vẫn còn sống — mỗi lần gọi
        //    generateOtp() đều khiến caller gửi 1 email mới, nên phải áp dụng cho MỌI lần gọi,
        //    không riêng gì lúc sinh mã mới). Kiểm tra trước rate-limit theo giờ để lần gọi bị
        //    chặn bởi cooldown không "tốn" một suất trong hạn mức theo giờ.
        if (redis.exists(cooldownKey)) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Vui lòng đợi trước khi yêu cầu gửi lại OTP");
        }

        // 1. Rate limit: tối đa N lần gửi / giờ / email
        long sendCount = redis.increment(RedisKeys.otpRateLimitKey(email), RedisKeys.TTL_OTP_RATE_LIMIT);
        if (sendCount > maxSendsPerHour) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Bạn đã yêu cầu OTP quá nhiều lần, thử lại sau 1 giờ");
        }

        String key = RedisKeys.otpCodeKey(type, email);

        // 2. OTP cũ còn sống → gửi lại ĐÚNG mã đó, chỉ gia hạn TTL.
        //    Tránh mail cũ đến trễ / bị reclaimer gửi lại chứa mã đã bị thay → user nhập "đúng" vẫn báo sai.
        //    Không reset bộ đếm nhập sai (cùng mã = cùng lượt thử, tránh brute-force qua resend).
        String existing = redis.get(key);
        if (existing != null) {
            redis.extendTtl(key, RedisKeys.TTL_OTP);
            redis.set(cooldownKey, "1", resendCooldownSeconds);
            return existing;
        }

        // 3. Sinh OTP ngẫu nhiên (SecureRandom, đủ otpLength chữ số)
        StringBuilder otp = new StringBuilder(otpLength);
        for (int i = 0; i < otpLength; i++) {
            otp.append(RANDOM.nextInt(10));
        }

        // 4. Lưu Redis với TTL, reset bộ đếm nhập sai (OTP mới = số lần thử mới)
        redis.set(key, otp.toString(), RedisKeys.TTL_OTP);
        redis.delete(RedisKeys.otpVerifyAttemptKey(type, email));
        redis.set(cooldownKey, "1", resendCooldownSeconds);

        return otp.toString();
    }

    @Override
    public void verifyOtp(String type, String email, String otp) {
        String key = RedisKeys.otpCodeKey(type, email);
        String attemptKey = RedisKeys.otpVerifyAttemptKey(type, email);

        // 1. Đã nhập sai quá số lần cho phép → chặn luôn, không cho thử tiếp
        if (redis.getCounter(attemptKey) >= maxVerifyAttempts) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Bạn đã nhập sai OTP quá nhiều lần, vui lòng yêu cầu mã mới");
        }

        String stored = redis.get(key);
        if (stored == null) {
            throw new ApiException(ErrorCode.OTP_EXPIRED);
        }

        // 2. Nhập sai → đếm số lần sai, chạm ngưỡng thì vô hiệu hóa OTP
        if (!stored.equals(otp)) {
            long failCount = redis.increment(attemptKey, RedisKeys.TTL_OTP);
            if (failCount >= maxVerifyAttempts) {
                redis.delete(key);
                throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Bạn đã nhập sai OTP quá nhiều lần, vui lòng yêu cầu mã mới");
            }
            throw new ApiException(ErrorCode.OTP_INVALID);
        }

        // 3. Đúng → OTP dùng 1 lần, xóa cả mã lẫn bộ đếm
        redis.delete(key);
        redis.delete(attemptKey);
    }

    @Override
    public void invalidate(String type, String email) {
        redis.delete(RedisKeys.otpCodeKey(type, email));
        redis.delete(RedisKeys.otpVerifyAttemptKey(type, email));
    }
}
