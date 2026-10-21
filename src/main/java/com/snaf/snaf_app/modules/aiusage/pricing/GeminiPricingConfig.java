package com.snaf.snaf_app.modules.aiusage.pricing;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Giá Gemini (USD / 1 triệu token) dùng để tính cost_usd snapshot cho mỗi dòng
 * ai_usage_logs — xem app.gemini.pricing trong application.yaml.
 *
 * LƯU Ý: các giá trị mặc định (default trong ${...}) là giá PLACEHOLDER, PHẢI đối chiếu
 * lại với trang giá chính thức của Vertex AI cho model gemini-3.8-flash trước khi dùng số
 * liệu cost_usd/cost_vnd cho mục đích tài chính thật.
 */
@Getter
@Component
public class GeminiPricingConfig {

    private static final BigDecimal ONE_MILLION = BigDecimal.valueOf(1_000_000);
    private static final int COST_SCALE = 8;

    @Value("${app.gemini.pricing.input-per-million}")
    private BigDecimal inputPerMillion;

    @Value("${app.gemini.pricing.cached-input-per-million}")
    private BigDecimal cachedInputPerMillion;

    @Value("${app.gemini.pricing.output-per-million}")
    private BigDecimal outputPerMillion;

    @Value("${app.gemini.pricing.usd-to-vnd}")
    private BigDecimal usdToVnd;

    // Gemini dự phòng (app.gemini.fallback-model, bước 2 của chuỗi) — giá riêng nếu khác model chính.
    @Value("${app.gemini.fallback-model:}")
    private String fallbackModel;

    @Value("${app.gemini.fallback-pricing.input-per-million}")
    private BigDecimal fallbackInputPerMillion;

    @Value("${app.gemini.fallback-pricing.cached-input-per-million}")
    private BigDecimal fallbackCachedInputPerMillion;

    @Value("${app.gemini.fallback-pricing.output-per-million}")
    private BigDecimal fallbackOutputPerMillion;

    // DeepSeek (bước dự phòng cuối, xem DeepSeekClient) — mặc định lấy giá GIỜ CAO ĐIỂM (cao hơn).
    @Value("${app.deepseek.pricing.input-per-million:0.30}")
    private BigDecimal deepSeekInputPerMillion;

    @Value("${app.deepseek.pricing.cached-input-per-million:0.006}")
    private BigDecimal deepSeekCachedInputPerMillion;

    @Value("${app.deepseek.pricing.output-per-million:1.20}")
    private BigDecimal deepSeekOutputPerMillion;

    // Claude (model dự phòng, xem ClaudeClient) — giá Vertex AI vùng global.
    @Value("${app.claude.pricing.input-per-million:0.10}")
    private BigDecimal claudeInputPerMillion;

    @Value("${app.claude.pricing.cached-input-per-million:0.01}")
    private BigDecimal claudeCachedInputPerMillion;

    @Value("${app.claude.pricing.output-per-million:0.50}")
    private BigDecimal claudeOutputPerMillion;

    /**
     * cost = ((prompt - cached) * inputPrice + cached * cachedInputPrice
     *          + (output + thinking) * outputPrice) / 1_000_000
     * Thinking token tính giá như output token (Google gộp chung billing "output").
     * Chọn bảng giá theo model: "claude-*" → Claude, "deepseek-*" → DeepSeek, đúng fallback-model → Gemini dự phòng,
     * còn lại → Gemini chính.
     */
    public BigDecimal computeCostUsd(String model, int promptTokens, int cachedTokens, int outputTokens,
                                     int thinkingTokens) {
        BigDecimal input = inputPerMillion;
        BigDecimal cachedInput = cachedInputPerMillion;
        BigDecimal output = outputPerMillion;
        if (model != null && model.startsWith("claude")) {
            input = claudeInputPerMillion;
            cachedInput = claudeCachedInputPerMillion;
            output = claudeOutputPerMillion;
        } else if (model != null && model.startsWith("deepseek")) {
            input = deepSeekInputPerMillion;
            cachedInput = deepSeekCachedInputPerMillion;
            output = deepSeekOutputPerMillion;
        } else if (model != null && model.equals(fallbackModel)) {
            input = fallbackInputPerMillion;
            cachedInput = fallbackCachedInputPerMillion;
            output = fallbackOutputPerMillion;
        }

        int uncachedPrompt = Math.max(promptTokens - cachedTokens, 0);
        BigDecimal promptCost = BigDecimal.valueOf(uncachedPrompt).multiply(input);
        BigDecimal cachedCost = BigDecimal.valueOf(cachedTokens).multiply(cachedInput);
        BigDecimal outputCost = BigDecimal.valueOf((long) outputTokens + thinkingTokens).multiply(output);

        return promptCost.add(cachedCost).add(outputCost)
                .divide(ONE_MILLION, COST_SCALE, RoundingMode.HALF_UP);
    }

    /** Quy đổi USD → VNĐ tại thời điểm đọc (tỷ giá hiện tại), làm tròn tới đồng. */
    public BigDecimal toVnd(BigDecimal usd) {
        if (usd == null) {
            return BigDecimal.ZERO;
        }
        return usd.multiply(usdToVnd).setScale(0, RoundingMode.HALF_UP);
    }
}
