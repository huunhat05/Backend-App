package com.snaf.snaf_app.shared.infrastructure.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity // bật @PreAuthorize("hasRole('ADMIN')") trên controller/service
@RequiredArgsConstructor
public class SecurityConfig {

    // Các endpoint public, không cần đăng nhập
    // (JwtAuthenticationFilter cũng dùng danh sách này để bỏ qua việc parse token)
    // Liệt kê tường minh từng endpoint auth thay vì wildcard /api/v1/auth/**:
    // tránh việc thêm endpoint cần đăng nhập sau này (vd /me, /change-password) bị
    // vô tình public. Lưu ý /refresh và /logout vẫn phải public — chúng tự xử lý
    // token thủ công và không được để JwtAuthenticationFilter chặn access token hết hạn.
    public static final String[] PUBLIC_ENDPOINTS = {
            "/api/v1/auth/register",
            "/api/v1/auth/verify-otp",
            "/api/v1/auth/resend-otp",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/auth/login",
            "/api/v1/auth/google",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            // Cấu hình cập nhật app, thông báo, và status gộp — client gọi khi khởi động, không cần đăng nhập
            "/api/v1/app/update-config",
            "/api/v1/app/announcement",
            "/api/v1/app/status",
            // Webhook SePay — server-to-server, xác thực bằng HMAC (X-SePay-Signature) trong
            // controller thay cho JWT. Chỉ mở đúng path này, KHÔNG mở /api/v1/billing/**.
            "/api/v1/billing/webhooks/sepay",
            // Link theo dõi chiến dịch marketing (GET /l/{code}, bản cũ /api/v1/l/{code}) — người xem bấm từ mạng xã hội,
            // không có token. Controller luôn 302, không bao giờ trả lỗi.
            "/api/v1/l/*",
            "/l/*",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            // Health endpoint cho Docker healthcheck (wget không gửi token).
            // Chỉ mở /health, KHÔNG mở toàn bộ /actuator/** để tránh lộ info/env/metrics.
            "/actuator/health",
            "/actuator/health/**",
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final MaintenanceFilter maintenanceFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    @Value("${app.cors.allowed-origin-patterns}")
    private List<String> corsAllowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable()) // dùng JWT, không cần CSRF
                // CORS cho Flutter web: CorsFilter đứng đầu chuỗi nên preflight OPTIONS được trả
                // luôn, không bị JwtAuthenticationFilter/authorizeHttpRequests chặn 401.
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .anyRequest().authenticated()
                )
                // Trả lỗi 401/403 dạng JSON đúng format ApiResponse thay vì response rỗng mặc định
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                // Kiểm tra bảo trì trước JWT (503 phải trả trước khi parse token).
                // Mốc phải là filter built-in có order đăng ký (UsernamePasswordAuthenticationFilter) —
                // KHÔNG dùng JwtAuthenticationFilter (custom, chưa có order) làm mốc, sẽ ném
                // IllegalArgumentException "does not have a registered order". maintenanceFilter
                // được add TRƯỚC jwtAuthenticationFilter nên vẫn chạy trước trong chuỗi filter.
                .addFilterBefore(maintenanceFilter, UsernamePasswordAuthenticationFilter.class)
                // Xác thực JWT trước khi vào các filter authentication mặc định
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    // Origin được phép gọi API từ browser. Dùng pattern vì `flutter run -d chrome` chọn port ngẫu nhiên.
    // Token đi qua header Authorization (không dùng cookie) nên không cần allowCredentials.
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(corsAllowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setMaxAge(3600L); // cache preflight 1 giờ

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
