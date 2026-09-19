package com.snaf.snaf_app.modules.aiusage.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 1 ngày (lịch VN) trong AiUsageSummaryResponse.daily. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageDailyResponse {

    private LocalDate date;
    private long calls;
    private long totalTokens;
    private BigDecimal costUsd;
    private BigDecimal costVnd;
}
