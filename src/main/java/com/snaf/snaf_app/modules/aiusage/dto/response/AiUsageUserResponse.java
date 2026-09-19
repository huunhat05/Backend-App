package com.snaf.snaf_app.modules.aiusage.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** 1 dòng của GET /api/v1/admin/ai-usage/users — aggregate theo account trong khoảng ngày. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageUserResponse {

    private UUID accountId;
    private String email;
    private String fullName;

    private long calls;
    private long successCalls;
    private long noFoodCalls;
    private long failedCalls;
    private long cacheHitCalls;

    private long totalTokens;
    private BigDecimal costUsd;
    private BigDecimal costVnd;

    private LocalDateTime lastUsedAt;
}
