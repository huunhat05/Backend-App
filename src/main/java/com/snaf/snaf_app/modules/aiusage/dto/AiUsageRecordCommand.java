package com.snaf.snaf_app.modules.aiusage.dto;

import com.snaf.snaf_app.modules.aiusage.enums.AiUsageFeature;
import com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus;
import lombok.Builder;

import java.util.UUID;

/** Tham số ghi 1 dòng ai_usage_logs — xem AiUsageRecordService. */
@Builder
public record AiUsageRecordCommand(
        UUID accountId,
        AiUsageFeature feature,
        String model,
        AiUsageStatus status,
        int promptTokens,
        int cachedTokens,
        int outputTokens,
        int thinkingTokens,
        int totalTokens,
        Integer latencyMs,
        boolean hasNote,
        String errorCode
) {
}
