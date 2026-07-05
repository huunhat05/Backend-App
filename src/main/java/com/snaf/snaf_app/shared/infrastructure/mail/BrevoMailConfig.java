package com.snaf.snaf_app.shared.infrastructure.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Cấu hình RestClient dùng riêng cho Brevo (gửi email giao dịch qua HTTP API).
 *
 * - base-url từ app.brevo.api-url (mặc định https://api.brevo.com/v3/).
 * - Header "api-key" (Brevo API key loại xkeysib-...) gắn sẵn vào mọi request.
 * - accept/content-type = application/json.
 * - connect-timeout & read-timeout bảo vệ app khỏi Brevo chậm/chết; hết timeout thì
 *   MailService bắt exception và coi như gửi thất bại (chuyển sang retry qua reclaimer,
 *   xem MailStreamConfig).
 *
 * Dùng JdkClientHttpRequestFactory bọc java.net.http.HttpClient (built-in từ Java 11+,
 * không cần thêm dependency): HttpClient tự quản lý connection pool + keep-alive + HTTP/2,
 * khác với SimpleClientHttpRequestFactory (mỗi request 1 kết nối mới, không pool) — quan
 * trọng vì mail được gửi liên tục từ nhiều consumer thread (xem MailStreamConfig).
 * connect-timeout đặt trên HttpClient; read-timeout đặt riêng trên request factory vì
 * HttpClient không có khái niệm "read timeout" tổng quát.
 */
@Configuration
public class BrevoMailConfig {

    @Bean
    public RestClient brevoRestClient(
            @Value("${app.brevo.api-url:https://api.brevo.com/v3/}") String apiUrl,
            @Value("${app.brevo.api-key:}") String apiKey,
            @Value("${app.brevo.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${app.brevo.read-timeout-ms:5000}") int readTimeoutMs) {

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .version(HttpClient.Version.HTTP_2)
                .build();

        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        return RestClient.builder()
                .baseUrl(apiUrl)
                .defaultHeader("api-key", apiKey)
                .defaultHeader("accept", MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader("content-type", MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(factory)
                .build();
    }
}
