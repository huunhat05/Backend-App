package com.snaf.snaf_app.modules.aiusage.repository;

import java.math.BigDecimal;

/** Projection dùng chung cho summary toàn hệ thống (GET /summary) và totals của 1 account
 * (GET /users/{accountId}/logs) — cùng shape, chỉ khác điều kiện WHERE ở query. */
public interface AiUsageSummaryAggregateView {

    Long getTotalCalls();

    Long getSuccessCalls();

    Long getNoFoodCalls();

    Long getFailedCalls();

    Long getCacheHitCalls();

    Long getPromptTokens();

    Long getCachedTokens();

    Long getOutputTokens();

    Long getThinkingTokens();

    Long getTotalTokens();

    BigDecimal getCostUsd();

    Long getActiveUsers();
}
