package com.snaf.snaf_app.shared.infrastructure.caches.config;

import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Hai instance Redis tách biệt theo MỤC ĐÍCH (không phải để cách ly):
 * - persistent (@Primary): AOF + no-evict — chứa state có thẩm quyền
 *   (OTP, refresh token, blacklist) và stream/queue. Service auth inject
 *   RedisSupported đơn lẻ → tự lấy bean này nhờ @Primary.
 * - cache: LRU + ephemeral — dành cho cache thật sau này. Kết nối lazy nên
 *   container cache chưa chạy cũng không làm app fail lúc khởi động.
 *
 * Tự định nghĩa RedisConnectionFactory → Spring Boot RedisAutoConfiguration
 * tự back off (@ConditionalOnMissingBean), nên KHÔNG dùng spring.data.redis nữa.
 */
@Configuration
public class RedisConfig {

    @Value("${app.redis.persistent.host}")
    private String persistentHost;

    @Value("${app.redis.persistent.port}")
    private int persistentPort;

    @Value("${app.redis.persistent.password:}")
    private String persistentPassword;

    @Value("${app.redis.cache.host}")
    private String cacheHost;

    @Value("${app.redis.cache.port}")
    private int cachePort;

    @Value("${app.redis.cache.password:}")
    private String cachePassword;

    @Bean
    @Primary
    public LettuceConnectionFactory persistentRedisConnectionFactory() {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration(persistentHost, persistentPort);
        if (persistentPassword != null && !persistentPassword.isEmpty()) {
            config.setPassword(RedisPassword.of(persistentPassword));
        }
        return new LettuceConnectionFactory(config);
    }

    @Bean
    public LettuceConnectionFactory cacheRedisConnectionFactory() {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration(cacheHost, cachePort);
        if (cachePassword != null && !cachePassword.isEmpty()) {
            config.setPassword(RedisPassword.of(cachePassword));
        }
        LettuceConnectionFactory factory = new LettuceConnectionFactory(config);
        factory.setEagerInitialization(false); // lazy: cache Redis down vẫn boot được
        return factory;
    }

    @Bean(name = "persistentStringRedisTemplate")
    @Primary
    public StringRedisTemplate persistentStringRedisTemplate(
            @Qualifier("persistentRedisConnectionFactory") LettuceConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }

    @Bean(name = "cacheStringRedisTemplate")
    public StringRedisTemplate cacheStringRedisTemplate(
            @Qualifier("cacheRedisConnectionFactory") LettuceConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }

    @Bean(name = "persistentRedis")
    @Primary
    public RedisSupported persistentRedis(
            @Qualifier("persistentStringRedisTemplate") StringRedisTemplate t) {
        return new RedisSupported(t);
    }

    @Bean(name = "cacheRedis")
    public RedisSupported cacheRedis(
            @Qualifier("cacheStringRedisTemplate") StringRedisTemplate t) {
        return new RedisSupported(t);
    }
}
