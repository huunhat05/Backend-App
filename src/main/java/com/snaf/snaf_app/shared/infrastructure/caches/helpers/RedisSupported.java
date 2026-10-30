package com.snaf.snaf_app.shared.infrastructure.caches.helpers;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// Không còn @Component: được tạo thành 2 bean (persistentRedis/cacheRedis) trong RedisConfig
@Slf4j
@RequiredArgsConstructor
public class RedisSupported {

    private final StringRedisTemplate redisTemplate;

    /** Execute one atomic transition; Redis and transport errors propagate to the caller. */
    public String executeStringScript(String script, List<String> keys, String... arguments) {
        return redisTemplate.execute(new DefaultRedisScript<>(script, String.class), keys, (Object[]) arguments);
    }

    // Check-then-increment nguyên tử: chỉ INCR khi counter < limit (lần bị từ chối KHÔNG tăng);
    // đặt TTL khi key mới tạo. Trả -1 nếu đã chạm hạn mức.
    private static final DefaultRedisScript<Long> CONSUME_SCRIPT = new DefaultRedisScript<>("""
            local cur = tonumber(redis.call('GET', KEYS[1]) or '0')
            if cur >= tonumber(ARGV[1]) then return -1 end
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2])) end
            return n
            """, Long.class);

    // Hoàn lại 1 lượt, không xuống dưới 0 (giữ nguyên TTL hiện có).
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>("""
            local cur = tonumber(redis.call('GET', KEYS[1]) or '0')
            if cur <= 0 then return 0 end
            return redis.call('DECR', KEYS[1])
            """, Long.class);

    // ── String operations ──────────────────────────────────

    public void set(String key, String value, long ttlSeconds) {
        redisTemplate.opsForValue().set(key, value, ttlSeconds, TimeUnit.SECONDS);
    }

    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    // ── Set operations ─────────────────────────────────────

    public void setSet(String key, Set<String> values, long ttlSeconds) {
        redisTemplate.delete(key);
        if (!values.isEmpty()) {
            redisTemplate.opsForSet().add(key, values.toArray(new String[0]));
            redisTemplate.expire(key, ttlSeconds, TimeUnit.SECONDS);
        }
    }

    public Set<String> getSet(String key) {
        Set<String> members = redisTemplate.opsForSet().members(key);
        if (members == null || members.isEmpty()) return null;
        return members;
    }

    // ── Counter operations ─────────────────────────────────

    public long increment(String key, long ttlSeconds) {
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            redisTemplate.expire(key, ttlSeconds, TimeUnit.SECONDS);
        }
        return count != null ? count : 0L;
    }

    /** @return counter sau khi tăng, hoặc -1 nếu counter đã >= limit (không tăng). */
    public long incrementIfBelow(String key, long limit, long ttlSeconds) {
        Long result = redisTemplate.execute(CONSUME_SCRIPT, List.of(key), String.valueOf(limit), String.valueOf(ttlSeconds));
        return result != null ? result : -1L;
    }

    /** Giảm counter 1 đơn vị, không xuống dưới 0. */
    public void decrementFloorZero(String key) {
        redisTemplate.execute(RELEASE_SCRIPT, List.of(key));
    }

    public long getCounter(String key) {
        String value = redisTemplate.opsForValue().get(key);
        if (value == null) return 0L;
        return Long.parseLong(value);
    }

    // ── Common operations ──────────────────────────────────

    public void delete(String key) {
        redisTemplate.delete(key);
    }

    public boolean exists(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    public long getTtl(String key) {
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        return ttl != null ? ttl : -2L;
    }

    public void extendTtl(String key, long ttlSeconds) {
        redisTemplate.expire(key, ttlSeconds, TimeUnit.SECONDS);
    }
}
