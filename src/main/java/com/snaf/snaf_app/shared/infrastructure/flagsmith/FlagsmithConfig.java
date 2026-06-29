package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Cấu hình RestClient dùng riêng cho Flagsmith.
 *
 * - base-url từ app.flagsmith.api-url (phải kết thúc bằng /api/v1/).
 * - Header X-Environment-Key gắn sẵn vào mọi request.
 * - connect-timeout và read-timeout bảo vệ app khỏi Flagsmith chậm/chết —
 *   nếu hết timeout, FlagsmithService giữ nguyên last-good snapshot (fail-safe).
 *
 * SimpleClientHttpRequestFactory (Spring 7.0.x) có setConnectTimeout(Duration)
 * và setReadTimeout(Duration). Không dùng ClientHttpRequestFactoryBuilder /
 * ClientHttpRequestFactorySettings vì chúng không có mặt trong spring-web-7.0.8.
 */
@Configuration
public class FlagsmithConfig {

    @Bean
    public RestClient flagsmithRestClient(
            @Value("${app.flagsmith.api-url:https://edge.api.flagsmith.com/api/v1/}") String apiUrl,
            @Value("${app.flagsmith.environment-key:}") String envKey,
            @Value("${app.flagsmith.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${app.flagsmith.read-timeout-ms:2000}") int readTimeoutMs) {

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        return RestClient.builder()
                .baseUrl(apiUrl)
                .defaultHeader("X-Environment-Key", envKey)
                .requestFactory(factory)
                .build();
    }
}
