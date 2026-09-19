package com.snaf.snaf_app.modules.aiusage.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** GET /api/v1/admin/ai-usage/summary. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageSummaryResponse {

    private LocalDate from;
    private LocalDate to;

    private long totalCalls;
    private long successCalls;
    private long noFoodCalls;
    private long failedCalls;
    private long cacheHitCalls;

    private long promptTokens;
    private long cachedTokens;
    private long outputTokens;
    private long thinkingTokens;
    private long totalTokens;

    private BigDecimal costUsd;
    private BigDecimal costVnd;

    private long activeUsers;

    private List<AiUsageDailyResponse> daily;
}
