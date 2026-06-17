package com.snaf.snaf_app.shared.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Bật JPA Auditing để BaseEntity tự điền created_at / updated_at
 * (@CreatedDate / @LastModifiedDate) khi insert/update.
 */
@Configuration
@EnableJpaAuditing
public class JpaConfig {
}
