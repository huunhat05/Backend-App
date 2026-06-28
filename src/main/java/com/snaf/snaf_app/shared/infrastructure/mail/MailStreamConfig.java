package com.snaf.snaf_app.shared.infrastructure.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer.StreamMessageListenerContainerOptions;

import java.net.InetAddress;
import java.time.Duration;

/**
 * Dựng consumer group + container đọc stream:mail (Redis persistent).
 *
 * - Tạo group idempotent TRƯỚC khi container.start() (chỉ nuốt BUSYGROUP,
 *   lỗi khác phải nổi lên — group thiếu mà chạy tiếp sẽ poll lỗi âm thầm).
 * - ReadOffset.latest() ($) khi tạo group: KHÔNG replay OTP cũ sau downtime.
 * - Auto-ack: phù hợp giai đoạn chưa có reclaimer (xem OtpEmailStreamConsumer).
 */
@Slf4j
@Configuration
public class MailStreamConfig {

    private final StringRedisTemplate redisTemplate;
    private final LettuceConnectionFactory connectionFactory;
    private final OtpEmailStreamConsumer consumer;
    private final String streamKey;
    private final String group;

    public MailStreamConfig(
            @Qualifier("persistentStringRedisTemplate") StringRedisTemplate redisTemplate,
            @Qualifier("persistentRedisConnectionFactory") LettuceConnectionFactory connectionFactory,
            OtpEmailStreamConsumer consumer,
            @Value("${app.mail-queue.stream}") String streamKey,
            @Value("${app.mail-queue.group}") String group) {
        this.redisTemplate = redisTemplate;
        this.connectionFactory = connectionFactory;
        this.consumer = consumer;
        this.streamKey = streamKey;
        this.group = group;
    }

    @Bean(destroyMethod = "stop")
    public StreamMessageListenerContainer<String, MapRecord<String, String, String>> mailStreamContainer() {
        createGroupIfAbsent();

        StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainerOptions.builder()
                        .pollTimeout(Duration.ofSeconds(1))
                        .serializer(StringRedisSerializer.UTF_8)
                        .build();

        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(connectionFactory, options);

        container.receiveAutoAck(
                Consumer.from(group, consumerName()),
                StreamOffset.create(streamKey, ReadOffset.lastConsumed()),
                consumer);

        container.start();
        return container;
    }

    /** Tạo group nếu chưa có; createGroup tự MKSTREAM nên stream chưa tồn tại cũng ok. */
    private void createGroupIfAbsent() {
        try {
            redisTemplate.opsForStream().createGroup(streamKey, ReadOffset.latest(), group);
            log.info("Đã tạo consumer group '{}' trên stream '{}'", group, streamKey);
        } catch (Exception e) {
            // Lettuce bọc lỗi: RedisSystemException("Error in execution") -> cause là
            // RedisBusyException("BUSYGROUP ..."). Phải quét cả chuỗi cause, không chỉ
            // message ngoài cùng — nếu không group đã tồn tại sẽ làm app crash khi restart.
            if (isBusyGroup(e)) {
                log.debug("Consumer group '{}' đã tồn tại trên stream '{}'", group, streamKey);
            } else {
                throw e; // lỗi khác BUSYGROUP → để nổi lên, đừng chạy tiếp âm thầm
            }
        }
    }

    /** True nếu bất kỳ tầng cause nào báo BUSYGROUP (consumer group đã tồn tại). */
    private boolean isBusyGroup(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains("BUSYGROUP")) {
                return true;
            }
        }
        return false;
    }

    /** Mỗi instance một consumer name riêng (theo hostname) để scale + reclaim đúng. */
    private String consumerName() {
        try {
            return "mail-" + InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "mail-consumer";
        }
    }
}
