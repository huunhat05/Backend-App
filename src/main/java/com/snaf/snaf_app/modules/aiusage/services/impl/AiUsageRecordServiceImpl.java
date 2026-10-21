package com.snaf.snaf_app.modules.aiusage.services.impl;

import com.snaf.snaf_app.modules.aiusage.dto.AiUsageRecordCommand;
import com.snaf.snaf_app.modules.aiusage.entity.AiUsageLog;
import com.snaf.snaf_app.modules.aiusage.pricing.GeminiPricingConfig;
import com.snaf.snaf_app.modules.aiusage.repository.AiUsageLogRepository;
import com.snaf.snaf_app.modules.aiusage.services.AiUsageRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * @Async (xem AsyncConfig#@EnableAsync) — chạy trên thread pool riêng, KHÔNG chặn request
 * /meals/analyze. Tự bắt mọi lỗi (DB down, v.v...) — mất 1 dòng log usage không được phép
 * làm hỏng response đã trả cho user.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiUsageRecordServiceImpl implements AiUsageRecordService {

    private final AiUsageLogRepository aiUsageLogRepository;
    private final GeminiPricingConfig pricingConfig;

    @Override
    @Async
    public void record(AiUsageRecordCommand command) {
        try {
            BigDecimal costUsd = pricingConfig.computeCostUsd(command.model(),
                    command.promptTokens(), command.cachedTokens(), command.outputTokens(), command.thinkingTokens());

            AiUsageLog entity = AiUsageLog.builder()
                    .accountId(command.accountId())
                    .feature(command.feature())
                    .model(command.model())
                    .status(command.status())
                    .promptTokens(command.promptTokens())
                    .cachedTokens(command.cachedTokens())
                    .outputTokens(command.outputTokens())
                    .thinkingTokens(command.thinkingTokens())
                    .totalTokens(command.totalTokens())
                    .costUsd(costUsd)
                    .latencyMs(command.latencyMs())
                    .hasNote(command.hasNote())
                    .errorCode(command.errorCode())
                    .build();

            aiUsageLogRepository.save(entity);
        } catch (Exception ex) {
            log.warn("Ghi ai_usage_logs thất bại cho account {}: {}", command.accountId(), ex.toString());
        }
    }
}
