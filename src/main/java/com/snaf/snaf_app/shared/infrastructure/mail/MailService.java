package com.snaf.snaf_app.shared.infrastructure.mail;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.List;
import java.util.Map;

/**
 * Gửi email giao dịch (OTP) qua Brevo HTTP API — POST {base}/smtp/email.
 *
 * Không còn dùng Spring Mail / JavaMailSender: thay bằng REST call để tránh phụ thuộc
 * cổng SMTP và dễ log/timeout. Template HTML vẫn render bằng Thymeleaf như cũ
 * (templates/mail/otp-email.html). Xác thực bằng header "api-key" (cấu hình ở
 * {@link BrevoMailConfig}); sender lấy từ app.brevo.sender-* (domain PHẢI verify trên Brevo).
 */
@Slf4j
@Service
public class MailService {

    private final RestClient brevoRestClient;
    private final SpringTemplateEngine templateEngine;
    private final String senderEmail;
    private final String senderName;

    public MailService(
            RestClient brevoRestClient,
            SpringTemplateEngine templateEngine,
            @Value("${app.brevo.sender-email:no-reply@mail.xemtruyen.live}") String senderEmail,
            @Value("${app.brevo.sender-name:Snaf}") String senderName) {
        this.brevoRestClient = brevoRestClient;
        this.templateEngine = templateEngine;
        this.senderEmail = senderEmail;
        this.senderName = senderName;
    }

    /**
     * Gửi mail OTP dạng HTML (template Thymeleaf: templates/mail/otp-email.html).
     */
    public void sendOtpEmail(String to, String otp, long ttlMinutes) {
        Context context = new Context();
        context.setVariable("otp", otp);
        context.setVariable("ttlMinutes", ttlMinutes);
        String html = templateEngine.process("mail/otp-email", context);

        // Body theo schema Brevo /v3/smtp/email; RestClient serialize Map -> JSON qua Jackson.
        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", to)),
                "subject", "Mã OTP xác thực email",
                "htmlContent", html);

        try {
            brevoRestClient.post()
                    .uri("smtp/email")
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Đã gửi OTP email tới {} qua Brevo", to);
        } catch (HttpStatusCodeException e) {
            // Log status + response body (không log payload vì chứa OTP).
            // 429/5xx: lỗi tạm thời của Brevo → đáng retry (consumer sẽ không ack,
            // để reclaimer trong MailStreamConfig thử lại). 4xx khác (400/401...) thường
            // là lỗi cấu hình vĩnh viễn (sai domain/API key) — vẫn ném để consumer không
            // ack, nhưng reclaimer sẽ dừng retry sau max-delivery-attempts (poison message).
            HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
            boolean retryable = e.getStatusCode().value() == 429 || e.getStatusCode().is5xxServerError();
            log.error("Gửi OTP email (Brevo) thất bại tới {}: status={} retryable={} body={}",
                    to, status, retryable, e.getResponseBodyAsString());
            throw new ApiException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể gửi email xác thực");
        } catch (Exception e) {
            log.error("Gửi OTP email (Brevo) thất bại tới {}: ", to, e);
            throw new ApiException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể gửi email xác thực");
        }
    }
}
