package com.snaf.snaf_app.shared.infrastructure.caches.helpers;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Hạn mức gọi AI/ngày dùng chung cho FOOD_ANALYSIS, MEAL_SUGGESTION, COACH_CHAT — đếm bằng
 * Redis INCR theo key riêng của từng feature+account+ngày (xem RedisKeys). Persistent Redis
 * (không phải cacheRedis) vì đây là số liệu có thẩm quyền (đếm sai → user bị chặn nhầm hoặc
 * lạm dụng chi phí Gemini), giống {@code aiAnalyzeDailyKey} hiện có.
 */
@Component
@RequiredArgsConstructor
public class AiDailyQuota {

    private final RedisSupported redis;

    /**
     * INCR trước khi gọi Gemini (chống lạm dụng chi phí) — vượt hạn mức thì chặn luôn lần này.
     * @return số lượt đã dùng SAU khi tăng (tính cả lần này).
     */
    public long checkAndIncrement(String key, long dailyLimit, ErrorCode limitExceededCode) {
        long count = redis.increment(key, RedisKeys.TTL_AI_DAILY_COUNTER);
        if (count > dailyLimit) {
            throw new ApiException(limitExceededCode);
        }
        return count;
    }

    /** Số lượt còn lại hôm nay — đọc thuần (KHÔNG tăng counter). */
    public long remaining(String key, long dailyLimit) {
        long used = redis.getCounter(key);
        return Math.max(0, dailyLimit - used);
    }
}
