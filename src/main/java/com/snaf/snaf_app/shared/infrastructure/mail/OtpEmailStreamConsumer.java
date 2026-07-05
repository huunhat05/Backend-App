package com.snaf.snaf_app.shared.infrastructure.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Consumer đọc stream:mail và gửi mail OTP thật qua {@link MailService}.
 *
 * Manual-ack: chỉ XACK khi gửi mail THÀNH CÔNG. Nếu fail (Brevo lỗi/timeout),
 * message KHÔNG được ack — nó ở lại pending-entries-list (PEL) của consumer group
 * và được {@link MailStreamConfig} định kỳ XCLAIM lại (reclaimer) để thử gửi lại,
 * tới khi vượt quá app.mail-queue.max-delivery-attempts thì bị ack-bỏ (poison message).
 */
@Slf4j
@Component
public class OtpEmailStreamConsumer implements StreamListener<String, MapRecord<String, String, String>> {

    private final MailService mailService;
    private final StringRedisTemplate redisTemplate;
    private final String streamKey;
    private final String group;

    public OtpEmailStreamConsumer(
            MailService mailService,
            @Qualifier("persistentStringRedisTemplate") StringRedisTemplate redisTemplate,
            @Value("${app.mail-queue.stream}") String streamKey,
            @Value("${app.mail-queue.group}") String group) {
        this.mailService = mailService;
        this.redisTemplate = redisTemplate;
        this.streamKey = streamKey;
        this.group = group;
    }

    @Override
    public void onMessage(MapRecord<String, String, String> record) {
        // onMessage KHÔNG được throw ra ngoài — throw sẽ làm chết subscription của
        // container (xem MailStreamConfig). Mọi exception được nuốt trong tryDeliver().
        tryDeliver(record);
    }

    /**
     * Gửi mail cho 1 record; XACK nếu thành công. Dùng chung cho luồng đọc mới
     * (onMessage) lẫn reclaimer định kỳ trong {@link MailStreamConfig}, để logic
     * ack chỉ nằm ở một chỗ duy nhất.
     *
     * @return true nếu gửi thành công (đã ack), false nếu fail (chưa ack, còn pending).
     */
    boolean tryDeliver(MapRecord<String, String, String> record) {
        Map<String, String> value = record.getValue();
        String email = value.get(MailQueue.FIELD_EMAIL);
        try {
            mailService.sendOtpEmail(
                    email,
                    value.get(MailQueue.FIELD_OTP),
                    Long.parseLong(value.get(MailQueue.FIELD_TTL)));
            redisTemplate.opsForStream().acknowledge(streamKey, group, record.getId());
            return true;
        } catch (Exception e) {
            log.error("Gửi OTP email (từ stream) thất bại tới {}, giữ pending để reclaimer retry", email, e);
            return false;
        }
    }
}
