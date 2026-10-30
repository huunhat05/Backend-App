package com.snaf.snaf_app.shared.infrastructure.caches.helpers;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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

        lenient().when(redis.executeStringScript(anyString(), anyList(), any(String[].class)))
                .thenAnswer(inv -> {
                    String[] args = (String[]) inv.getRawArguments()[2];
                    List<String> keys = inv.getArgument(1);
                    // Match Redis's single-threaded atomic script boundary. TTL remains out of scope.
                    synchronized (store) {
                        return refreshTransition(store, setStore, keys, args);
                    }
                });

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

    private static String refreshTransition(Map<String, String> store, Map<String, Set<String>> sets,
                                            List<String> keys, String[] args) {
        String operation = args[0];
        String nextHash = args[1];
        String account = args[2];
        String family = args[3];
        String tokenPrefix = args[5];
        String familyPrefix = args[6];
        String accountPrefix = args[7];
        if (operation.equals("REVOKE_ALL")) {
            Set<String> families = sets.get(accountPrefix + account);
            if (families != null) {
                for (String id : new LinkedHashSet<>(families)) {
                    revokeFamily(store, sets, id, tokenPrefix, familyPrefix, accountPrefix);
                }
            }
            sets.remove(accountPrefix + account);
            return "OK";
        }
        if (!operation.equals("ISSUE")) {
            String value = store.get(keys.get(0));
            String[] parts = value == null ? new String[0] : value.split(":", -1);
            if (parts.length != 2 || !validAccount(parts[0]) || parts[1].isEmpty()) {
                String usedFamily = store.get(keys.get(1));
                if (usedFamily != null) {
                    revokeFamily(store, sets, usedFamily, tokenPrefix, familyPrefix, accountPrefix);
                    if (operation.equals("ROTATE")) return "REUSED:" + usedFamily;
                }
                store.remove(keys.get(0));
                return "INVALID";
            }
            account = parts[0];
            family = parts[1];
            if (operation.equals("REVOKE")) {
                revokeFamily(store, sets, family, tokenPrefix, familyPrefix, accountPrefix);
                store.remove(keys.get(0));
                Set<String> index = sets.get(accountPrefix + account);
                if (index != null) index.remove(family);
                return "OK";
            }
            if (!args[8].equals(store.get(familyPrefix + family))) {
                store.remove(keys.get(0));
                return "INVALID";
            }
        }
        if (operation.equals("ROTATE")) {
            store.remove(keys.get(0));
            store.put(keys.get(1), family);
        }
        store.put(tokenPrefix + nextHash, account + ":" + family);
        store.put(familyPrefix + family, nextHash);
        sets.computeIfAbsent(accountPrefix + account, ignored -> new LinkedHashSet<>()).add(family);
        return "OK:" + account;
    }

    private static void revokeFamily(Map<String, String> store, Map<String, Set<String>> sets,
                                     String family, String tokenPrefix, String familyPrefix, String accountPrefix) {
        String active = store.remove(familyPrefix + family);
        if (active == null) return;
        String value = store.remove(tokenPrefix + active);
        if (value == null) return;
        String[] parts = value.split(":", -1);
        if (parts.length != 2) return;
        Set<String> index = sets.get(accountPrefix + parts[0]);
        if (index != null) {
            index.remove(family);
            if (index.isEmpty()) sets.remove(accountPrefix + parts[0]);
        }
    }

    private static boolean validAccount(String value) {
        try {
            return java.util.UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
