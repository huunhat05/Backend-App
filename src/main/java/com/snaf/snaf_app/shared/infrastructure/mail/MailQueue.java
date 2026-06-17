package com.snaf.snaf_app.shared.infrastructure.mail;

import com.snaf.snaf_app.modules.auth.event.OtpEmailEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Producer đẩy yêu cầu gửi mail OTP vào Redis Stream (stream:mail) trên Redis
 * persistent. Phần gửi SMTP (chậm) do {@link OtpEmailStreamConsumer} xử lý.
 *
 * - MAXLEN ~ N (approximate trimming): chặn trần stream để không phình vô hạn.
 *   Dùng '~' (xấp xỉ) vì rẻ hơn nhiều so với cắt chính xác.
 * - Lưu lượng mail rất thấp (1 message/đăng ký) nên N rộng tay là đủ an toàn;
 *   rủi ro thật chỉ khi producer chạy loạn.
 */
@Slf4j
@Component
public class MailQueue {

    public static final String FIELD_EMAIL = "email";
    public static final String FIELD_OTP = "otp";
    public static final String FIELD_TTL = "ttlMinutes";

    private final StringRedisTemplate redisTemplate;
    private final String streamKey;
    private final long maxlen;

    public MailQueue(
            @Qualifier("persistentStringRedisTemplate") StringRedisTemplate redisTemplate,
            @Value("${app.mail-queue.stream}") String streamKey,
            @Value("${app.mail-queue.maxlen}") long maxlen) {
        this.redisTemplate = redisTemplate;
        this.streamKey = streamKey;
        this.maxlen = maxlen;
    }

    public void enqueue(OtpEmailEvent event) {
        MapRecord<String, String, String> record = StreamRecords.newRecord()
                .in(streamKey)
                .ofStrings(Map.of(
                        FIELD_EMAIL, event.email(),
                        FIELD_OTP, event.otp(),
                        FIELD_TTL, String.valueOf(event.ttlMinutes())));

        redisTemplate.opsForStream()
                .add(record, XAddOptions.maxlen(maxlen).approximateTrimming(true));
    }
}
