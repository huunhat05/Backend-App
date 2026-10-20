package com.snaf.snaf_app.modules.review.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * GET /api/v1/admin/reviews/summary.
 * overall*: mọi đánh giá hiện có (mỗi account 1 đánh giá mới nhất).
 * period*: đánh giá tạo/cập nhật trong [from, to] (lịch VN) — để xem xu hướng.
 * positive = 4–5 sao, negative = 1–2 sao.
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReviewSummaryResponse {

    private LocalDate from;
    private LocalDate to;

    private long overallCount;
    private BigDecimal overallAverage;
    /** "1".."5" → số đánh giá. */
    private Map<String, Long> overallDistribution;

    private long periodCount;
    private BigDecimal periodAverage;
    private long periodPositive;
    private long periodNegative;

    private List<Daily> daily;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Daily {
        private LocalDate date;
        private long count;
        private BigDecimal average;
    }
}
