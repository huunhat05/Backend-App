package com.snaf.snaf_app.modules.auth.event;

import com.snaf.snaf_app.shared.infrastructure.mail.MailQueue;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Producer: nhận OtpEmailEvent rồi ĐẨY vào Redis Stream (qua {@link MailQueue}).
 * Việc gửi SMTP thật do consumer của stream xử lý — request không chờ mail server.
 *
 * - AFTER_COMMIT: chỉ enqueue khi account đã lưu thành công (rollback → không enqueue).
 * - fallbackExecution = true: resend OTP (chỉ thao tác Redis, không có transaction)
 *   vẫn enqueue bình thường.
 * - KHÔNG @Async: XADD nhanh, chạy ngay trong callback after-commit; phần chậm (SMTP)
 *   đã tách sang consumer.
 *
 * Lưu ý độ bền: nếu app/Redis chết đúng kẽ giữa commit DB và XADD thì message vẫn mất
 * (cùng cửa sổ rủi ro như bản cũ). Queue mua được durability + retry ở phía consumer,
 * không lấp được kẽ này — /resend-otp vẫn là backstop.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OtpEmailListener {

    private final MailQueue mailQueue;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(OtpEmailEvent event) {
        try {
            mailQueue.enqueue(event);
        } catch (Exception e) {
            // Exception trong listener AFTER_COMMIT bị Spring nuốt → BẮT BUỘC tự log,
            // nếu không account sẽ vừa không có OTP vừa không có dấu vết lỗi.
            log.error("Đẩy OTP email vào queue thất bại cho {}", event.email(), e);
        }
    }
}
