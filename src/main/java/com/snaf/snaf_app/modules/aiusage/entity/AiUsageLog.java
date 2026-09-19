package com.snaf.snaf_app.modules.aiusage.entity;

import com.snaf.snaf_app.modules.aiusage.enums.AiUsageFeature;
import com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * 1 dòng = 1 lần gọi {@code GeminiFoodAnalysisService#analyze} đã đi qua validation +
 * daily-limit (cache hit vẫn được ghi — xem AiUsageStatus). Ghi nhận token dùng để tính
 * chi phí Gemini và phục vụ admin dashboard (/api/v1/admin/ai-usage).
 *
 * cost_usd là SNAPSHOT chi phí tính tại thời điểm gọi theo app.gemini.pricing lúc đó —
 * đổi giá sau này KHÔNG viết lại lịch sử (xem GeminiPricingConfig).
 */
@Entity
@Table(name = "ai_usage_logs")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageLog extends BaseEntity {

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "feature", nullable = false, length = 30)
    private AiUsageFeature feature;

    @Column(name = "model", length = 60)
    private String model;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiUsageStatus status;

    @Column(name = "prompt_tokens", nullable = false)
    @Builder.Default
    private Integer promptTokens = 0;

    @Column(name = "cached_tokens", nullable = false)
    @Builder.Default
    private Integer cachedTokens = 0;

    @Column(name = "output_tokens", nullable = false)
    @Builder.Default
    private Integer outputTokens = 0;

    @Column(name = "thinking_tokens", nullable = false)
    @Builder.Default
    private Integer thinkingTokens = 0;

    @Column(name = "total_tokens", nullable = false)
    @Builder.Default
    private Integer totalTokens = 0;

    @Column(name = "cost_usd", nullable = false, precision = 14, scale = 8)
    @Builder.Default
    private BigDecimal costUsd = BigDecimal.ZERO;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "has_note", nullable = false)
    @Builder.Default
    private Boolean hasNote = false;

    @Column(name = "error_code", length = 50)
    private String errorCode;
}
