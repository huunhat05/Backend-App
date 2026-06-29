package com.snaf.snaf_app.shared.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Bật @Async cho các tác vụ chạy nền (vd: gửi mail OTP sau khi commit).
 * Bật @Scheduled cho các job định kỳ (vd: refresh Flagsmith flags).
 * Dùng threadpool mặc định của Spring Boot cho cả hai
 * (cấu hình qua spring.task.execution.* / spring.task.scheduling.* nếu cần chỉnh pool).
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {
}
