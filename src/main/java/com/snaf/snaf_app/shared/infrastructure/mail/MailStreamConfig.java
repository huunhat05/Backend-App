package com.snaf.snaf_app.shared.infrastructure.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer.StreamMessageListenerContainerOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.net.InetAddress;
import java.time.Duration;
import java.util.List;

/**
 * Dựng consumer group + container đọc stream:mail (Redis persistent).
 *
 * - Tạo group idempotent TRƯỚC khi container.start() (chỉ nuốt BUSYGROUP,
 *   lỗi khác phải nổi lên — group thiếu mà chạy tiếp sẽ poll lỗi âm thầm).
 * - ReadOffset.latest() ($) khi tạo group: KHÔNG replay OTP cũ sau downtime.
 * - Container dùng ThreadPoolTaskExecutor riêng (app.mail-queue.concurrency luồng) và
 *   đăng ký từng ấy consumer (cùng group, tên khác nhau) để xử lý song song — 1 luồng
 *   HTTP call chậm tới Brevo không còn chặn toàn bộ hàng đợi.
 * - Manual-ack (xem {@link OtpEmailStreamConsumer}): chỉ XACK khi gửi thành công.
 *   Message fail ở lại PEL, được {@link #reclaimPendingMail()} XCLAIM lại định kỳ.
 */
@Slf4j
@Configuration
public class MailStreamConfig {

    /** Số lượng pending message quét mỗi lần reclaim — đủ lớn cho lưu lượng mail thấp. */
    private static final int RECLAIM_BATCH_SIZE = 100;

    private final StringRedisTemplate redisTemplate;
    private final LettuceConnectionFactory connectionFactory;
    private final OtpEmailStreamConsumer consumer;
    private final String streamKey;
    private final String group;
    private final int concurrency;
    private final long reclaimMinIdleMs;
    private final long maxDeliveryAttempts;

    public MailStreamConfig(
            @Qualifier("persistentStringRedisTemplate") StringRedisTemplate redisTemplate,
            @Qualifier("persistentRedisConnectionFactory") LettuceConnectionFactory connectionFactory,
            OtpEmailStreamConsumer consumer,
            @Value("${app.mail-queue.stream}") String streamKey,
            @Value("${app.mail-queue.group}") String group,
            @Value("${app.mail-queue.concurrency}") int concurrency,
            @Value("${app.mail-queue.reclaim-min-idle-ms}") long reclaimMinIdleMs,
            @Value("${app.mail-queue.max-delivery-attempts}") long maxDeliveryAttempts) {
        this.redisTemplate = redisTemplate;
        this.connectionFactory = connectionFactory;
        this.consumer = consumer;
        this.streamKey = streamKey;
        this.group = group;
        this.concurrency = concurrency;
        this.reclaimMinIdleMs = reclaimMinIdleMs;
        this.maxDeliveryAttempts = maxDeliveryAttempts;
    }

    /**
     * Thread pool riêng cho consumer đọc stream — Spring tự initialize/shutdown theo
     * vòng đời bean (ThreadPoolTaskExecutor implements InitializingBean/DisposableBean).
     */
    @Bean(destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor mailConsumerExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setThreadNamePrefix("mail-consumer-");
        return executor;
    }

    @Bean(destroyMethod = "stop")
    public StreamMessageListenerContainer<String, MapRecord<String, String, String>> mailStreamContainer() {
        createGroupIfAbsent();

        StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainerOptions.builder()
                        .pollTimeout(Duration.ofSeconds(1))
                        .serializer(StringRedisSerializer.UTF_8)
                        .executor(mailConsumerExecutor())
                        .build();

        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(connectionFactory, options);

        // Đăng ký `concurrency` consumer riêng biệt trong cùng group để chạy song song
        // trên thread pool ở trên. Mỗi consumer name unique theo hostname + index (giữ
        // triết lý scale-ngang: mỗi instance + mỗi thread một consumer riêng trong PEL).
        // Manual-ack: dùng receive() (KHÔNG dùng receiveAutoAck) — OtpEmailStreamConsumer
        // tự XACK khi gửi thành công.
        for (int i = 0; i < concurrency; i++) {
            container.receive(
                    Consumer.from(group, consumerName(i)),
                    StreamOffset.create(streamKey, ReadOffset.lastConsumed()),
                    consumer);
        }

        container.start();
        return container;
    }

    /**
     * Reclaimer định kỳ: quét message pending quá lâu (idle >= reclaim-min-idle-ms) của
     * consumer đã chết/treo, XCLAIM về cho instance hiện tại rồi thử gửi lại. Nếu một
     * message đã bị thử quá max-delivery-attempts lần thì ack-bỏ (poison message) để
     * tránh vòng lặp retry vô hạn — chỉ log error, không giữ mãi trong PEL.
     *
     * Dùng StreamOperations#pending(...) (XPENDING có filter IDLE) + #claim(...) (XCLAIM)
     * thay vì raw XAUTOCLAIM vì API sẵn có của Spring Data Redis đã đủ, không cần lệnh thô.
     */
    @Scheduled(fixedDelayString = "${app.mail-queue.reclaim-min-idle-ms}")
    public void reclaimPendingMail() {
        try {
            PendingMessages pending = redisTemplate.opsForStream()
                    .pending(streamKey, group, Range.unbounded(), RECLAIM_BATCH_SIZE, Duration.ofMillis(reclaimMinIdleMs));
            if (pending.isEmpty()) {
                return;
            }

            String reclaimerName = consumerName(0) + "-reclaimer";
            for (PendingMessage pm : pending) {
                if (pm.getTotalDeliveryCount() > maxDeliveryAttempts) {
                    // Poison message: đã thử đủ số lần cho phép, ack bỏ để giải phóng PEL
                    // thay vì retry vô hạn (vd payload luôn bị Brevo từ chối do sai domain).
                    redisTemplate.opsForStream().acknowledge(streamKey, group, pm.getId());
                    log.error("Bỏ OTP email id={} sau {} lần thử (vượt max-delivery-attempts={})",
                            pm.getIdAsString(), pm.getTotalDeliveryCount(), maxDeliveryAttempts);
                    continue;
                }

                // Type witness <String, String> cần thiết: opsForStream() là generic method,
                // javac không tự suy luận HK/HV qua chuỗi gọi lồng nhau (a().b()).
                List<MapRecord<String, String, String>> claimed = redisTemplate.<String, String>opsForStream()
                        .claim(streamKey, group, reclaimerName, Duration.ofMillis(reclaimMinIdleMs), pm.getId());
                for (MapRecord<String, String, String> record : claimed) {
                    consumer.tryDeliver(record);
                }
            }
        } catch (Exception e) {
            // Reclaimer chạy nền định kỳ — lỗi ở đây không được làm crash @Scheduled task
            // pool, chỉ log rồi thử lại ở lần chạy kế tiếp.
            log.error("Reclaim pending mail (stream '{}', group '{}') thất bại", streamKey, group, e);
        }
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

    /** Mỗi instance + mỗi thread một consumer name riêng (hostname + index) để scale + reclaim đúng. */
    private String consumerName(int index) {
        return "mail-" + hostname() + "-" + index;
    }

    private String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "consumer";
        }
    }
}
