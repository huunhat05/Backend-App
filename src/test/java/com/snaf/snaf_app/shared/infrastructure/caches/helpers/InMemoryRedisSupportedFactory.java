package com.snaf.snaf_app.shared.infrastructure.caches.helpers;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Test-only fake for {@link RedisSupported} backed by an in-memory {@link Map}, so
 * OtpServiceImpl / RefreshTokenServiceImpl (and cross-flow AuthServiceImpl scenarios that wire
 * them together) can be exercised with REAL logic across multiple calls (rotation, reuse
 * detection, rate-limit counters, invalidate, etc.) without a real Redis instance.
 *
 * All stubs are registered as {@code lenient()}: individual tests only exercise a subset of
 * RedisSupported's methods, and Mockito's strict stubbing would otherwise flag the untouched
 * ones in this shared factory as "unnecessary stubbing" on every single test.
 *
 * Deliberately does NOT implement TTL expiry (values never expire) — scenarios that depend on
 * real TTL passing (OTP-10, REFRESH-10) are out of scope for this fake and are covered instead
 * by the "needs integration env" list in the test report.
 */
public final class InMemoryRedisSupportedFactory {

    private InMemoryRedisSupportedFactory() {
    }

    public static RedisSupported create() {
        Map<String, String> store = new ConcurrentHashMap<>();
        Map<String, Set<String>> setStore = new ConcurrentHashMap<>();

        RedisSupported redis = mock(RedisSupported.class);

        lenient().doAnswer(inv -> {
            store.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(redis).set(anyString(), anyString(), anyLong());

        lenient().when(redis.get(anyString())).thenAnswer(inv -> store.get((String) inv.getArgument(0)));

        lenient().doAnswer(inv -> {
            store.remove((String) inv.getArgument(0));
            setStore.remove((String) inv.getArgument(0));
            return null;
        }).when(redis).delete(anyString());

        lenient().when(redis.exists(anyString())).thenAnswer(inv -> store.containsKey((String) inv.getArgument(0)));

        lenient().when(redis.increment(anyString(), anyLong())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            long val = store.containsKey(key) ? Long.parseLong(store.get(key)) : 0L;
            val++;
            store.put(key, String.valueOf(val));
            return val;
        });

        lenient().when(redis.incrementIfBelow(anyString(), anyLong(), anyLong())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            long limit = inv.getArgument(1);
            long val = store.containsKey(key) ? Long.parseLong(store.get(key)) : 0L;
            if (val >= limit) {
                return -1L;
            }
            val++;
            store.put(key, String.valueOf(val));
            return val;
        });

        lenient().doAnswer(inv -> {
            String key = inv.getArgument(0);
            long val = store.containsKey(key) ? Long.parseLong(store.get(key)) : 0L;
            if (val > 0) {
                store.put(key, String.valueOf(val - 1));
            }
            return null;
        }).when(redis).decrementFloorZero(anyString());

        lenient().when(redis.getCounter(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return store.containsKey(key) ? Long.parseLong(store.get(key)) : 0L;
        });

        lenient().doAnswer(inv -> null).when(redis).extendTtl(anyString(), anyLong());
        lenient().when(redis.getTtl(anyString())).thenReturn(300L);

        lenient().doAnswer(inv -> {
            String key = inv.getArgument(0);
            Set<String> values = inv.getArgument(1);
            setStore.put(key, new LinkedHashSet<>(values));
            return null;
        }).when(redis).setSet(anyString(), org.mockito.ArgumentMatchers.anySet(), anyLong());

        lenient().when(redis.getSet(anyString())).thenAnswer(inv -> setStore.get((String) inv.getArgument(0)));

        return redis;
    }
}
