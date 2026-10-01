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
     * Check-then-increment nguyên tử (Lua) trước khi gọi Gemini: chỉ tăng khi còn lượt; lần bị
     * từ chối KHÔNG làm tăng counter.
     * @return số lượt đã dùng SAU khi tăng (tính cả lần này).
     */
    public long checkAndIncrement(String key, long dailyLimit, ErrorCode limitExceededCode) {
        long count = redis.incrementIfBelow(key, dailyLimit, RedisKeys.TTL_AI_DAILY_COUNTER);
        if (count < 0) {
            throw new ApiException(limitExceededCode);
        }
        return count;
    }

    /** Hoàn lại 1 lượt đã tiêu khi lời gọi AI phía sau thất bại (không xuống dưới 0, không ném lỗi). */
    public void release(String key) {
        try {
            redis.decrementFloorZero(key);
        } catch (Exception ex) {
            // hoàn lượt là best-effort — không để che mất lỗi gốc của lời gọi AI
        }
    }

    /** Counter thô hôm nay — đọc thuần, KHÔNG tăng. */
    public long used(String key) {
        return redis.getCounter(key);
    }

    /** Số lượt còn lại hôm nay — đọc thuần (KHÔNG tăng counter). */
    public long remaining(String key, long dailyLimit) {
        return Math.max(0, dailyLimit - used(key));
    }
}
