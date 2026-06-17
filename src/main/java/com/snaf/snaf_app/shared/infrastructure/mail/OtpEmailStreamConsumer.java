package com.snaf.snaf_app.shared.infrastructure.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Consumer đọc stream:mail và gửi mail OTP thật qua {@link MailService}.
 *
 * Container đăng ký consumer này ở chế độ auto-ack (xem {@link MailStreamConfig}):
 * gửi mail fail thì chỉ log — coi như best-effort, user dùng /resend-otp làm
 * backstop (giữ nguyên triết lý gốc). Khi nào cần retry chắc chắn thì đổi sang
 * manual-ack + reclaimer XAUTOCLAIM trong cùng một thay đổi.
 */
@Slf4j
@Component
public class OtpEmailStreamConsumer implements StreamListener<String, MapRecord<String, String, String>> {

    private final MailService mailService;

    public OtpEmailStreamConsumer(MailService mailService) {
        this.mailService = mailService;
    }

    @Override
    public void onMessage(MapRecord<String, String, String> record) {
        Map<String, String> value = record.getValue();
        String email = value.get(MailQueue.FIELD_EMAIL);
        try {
            mailService.sendOtpEmail(
                    email,
                    value.get(MailQueue.FIELD_OTP),
                    Long.parseLong(value.get(MailQueue.FIELD_TTL)));
        } catch (Exception e) {
            // onMessage KHÔNG được throw (auto-ack đã ack): chỉ log để theo dõi.
            log.error("Gửi OTP email (từ stream) thất bại tới {}", email, e);
        }
    }
}
