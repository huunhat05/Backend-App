package com.snaf.snaf_app.modules.aiusage.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** 1 dòng log trong AiUsageUserLogsResponse.logs (GET /users/{accountId}/logs). */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageLogItemResponse {

    private UUID id;
    private LocalDateTime createdAt;
    private String status;
    private String model;

    private Integer promptTokens;
    private Integer cachedTokens;
    private Integer outputTokens;
    private Integer thinkingTokens;
    private Integer totalTokens;

    private BigDecimal costUsd;
    private BigDecimal costVnd;

    private Integer latencyMs;
    private Boolean hasNote;
    private String errorCode;
}
