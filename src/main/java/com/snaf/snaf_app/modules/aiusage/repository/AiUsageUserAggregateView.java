package com.snaf.snaf_app.modules.aiusage.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Projection cho GET /users — 1 dòng/account có ít nhất 1 log trong khoảng ngày. */
public interface AiUsageUserAggregateView {

    UUID getAccountId();

    String getEmail();

    String getFullName();

    Long getCalls();

    Long getSuccessCalls();

    Long getNoFoodCalls();

    Long getFailedCalls();

    Long getCacheHitCalls();

    Long getTotalTokens();

    BigDecimal getCostUsd();

    LocalDateTime getLastUsedAt();
}
