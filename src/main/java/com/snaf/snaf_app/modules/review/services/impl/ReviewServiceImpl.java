package com.snaf.snaf_app.modules.review.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.review.dto.request.SubmitReviewRequest;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewSummaryResponse;
import com.snaf.snaf_app.modules.review.entity.AppReview;
import com.snaf.snaf_app.modules.review.repository.AppReviewRepository;
import com.snaf.snaf_app.modules.review.services.ReviewService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.AdminDateRange;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Mỗi account 1 đánh giá (UNIQUE account_id) — PUT /reviews/me ghi đè. Thống kê admin xem
 * AppReviewRepository (mốc UTC naive, ngày gộp theo lịch VN).
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final LocalDateTime ALL_TIME_FROM = LocalDateTime.of(2000, 1, 1, 0, 0);
    private static final LocalDateTime ALL_TIME_TO = LocalDateTime.of(2100, 1, 1, 0, 0);

    private final AppReviewRepository reviewRepository;
    private final AccountRepository accountRepository;

    @Override
    @Transactional(readOnly = true)
    public ReviewResponse getMine(UUID accountId) {
        return reviewRepository.findByAccountId(accountId).map(r -> toResponse(r, null)).orElse(null);
    }

    @Override
    @Transactional
    public ReviewResponse submit(UUID accountId, SubmitReviewRequest request) {
        // Khóa dòng account để 2 request đồng thời của cùng user không cùng INSERT (vướng UNIQUE).
        accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        AppReview review = reviewRepository.findByAccountId(accountId)
                .orElseGet(() -> AppReview.builder().accountId(accountId).build());
        review.setRating(request.getRating().shortValue());
        review.setComment(blankToNull(request.getComment()));
        review.setAppVersion(blankToNull(request.getAppVersion()));
        review.setPlatform(request.getPlatform() == null ? null : request.getPlatform().toLowerCase(Locale.ROOT));
        return toResponse(reviewRepository.saveAndFlush(review), null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> search(String ratings, boolean withCommentOnly, String rawFrom, String rawTo,
                                               int page, int size) {
        LocalDateTime from = ALL_TIME_FROM;
        LocalDateTime to = ALL_TIME_TO;
        if (!isBlank(rawFrom) || !isBlank(rawTo)) {
            AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);
            from = range.fromUtc();
            to = range.toUtc();
        }

        Page<AppReview> reviews = reviewRepository.search(parseRatings(ratings), withCommentOnly, from, to,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE)));
        Map<UUID, Account> accounts = accountRepository
                .findAllById(reviews.getContent().stream().map(AppReview::getAccountId).toList()).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        return PageResponse.of(reviews.map(r -> toResponse(r, accounts.get(r.getAccountId()))));
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewSummaryResponse summary(String rawFrom, String rawTo) {
        AdminDateRange range = AdminDateRange.parse(rawFrom, rawTo);

        Map<String, Long> distribution = new LinkedHashMap<>();
        for (int star = 1; star <= 5; star++) {
            distribution.put(String.valueOf(star), 0L);
        }
        long overallCount = 0;
        long overallSum = 0;
        for (Object[] row : reviewRepository.overallDistribution()) {
            int star = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            distribution.put(String.valueOf(star), count);
            overallCount += count;
            overallSum += star * count;
        }

        Object[] period = reviewRepository.periodAggregate(range.fromUtc(), range.toUtc()).getFirst();
        List<ReviewSummaryResponse.Daily> daily = reviewRepository.dailyAggregate(range.fromUtc(), range.toUtc())
                .stream()
                .map(row -> ReviewSummaryResponse.Daily.builder()
                        .date(row[0] instanceof Date d ? d.toLocalDate() : (LocalDate) row[0])
                        .count(((Number) row[1]).longValue())
                        .average(round(row[2]))
                        .build())
                .toList();

        return ReviewSummaryResponse.builder()
                .from(range.from())
                .to(range.to())
                .overallCount(overallCount)
                .overallAverage(overallCount == 0 ? null
                        : BigDecimal.valueOf(overallSum).divide(BigDecimal.valueOf(overallCount), 2, RoundingMode.HALF_UP))
                .overallDistribution(distribution)
                .periodCount(((Number) period[0]).longValue())
                .periodAverage(round(period[1]))
                .periodPositive(((Number) period[2]).longValue())
                .periodNegative(((Number) period[3]).longValue())
                .daily(daily)
                .build();
    }

    /** "1,2" → {1,2}; rỗng → 1..5. */
    private static Set<Short> parseRatings(String raw) {
        if (isBlank(raw)) {
            return Set.of((short) 1, (short) 2, (short) 3, (short) 4, (short) 5);
        }
        try {
            Set<Short> result = Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(Short::parseShort)
                    .collect(Collectors.toCollection(TreeSet::new));
            if (result.isEmpty() || result.stream().anyMatch(r -> r < 1 || r > 5)) {
                throw new NumberFormatException();
            }
            return result;
        } catch (NumberFormatException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "rating phải là các số 1–5, cách nhau dấu phẩy");
        }
    }

    /** AVG của Postgres trả BigDecimal (numeric); null khi không có dòng nào. */
    private static BigDecimal round(Object avg) {
        if (avg == null) {
            return null;
        }
        BigDecimal value = avg instanceof BigDecimal b ? b : BigDecimal.valueOf(((Number) avg).doubleValue());
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static ReviewResponse toResponse(AppReview r, Account account) {
        return ReviewResponse.builder()
                .id(r.getId())
                .accountId(r.getAccountId())
                .email(account != null ? account.getEmail() : null)
                .fullName(account != null ? account.getFullName() : null)
                .rating(r.getRating())
                .comment(r.getComment())
                .appVersion(r.getAppVersion())
                .platform(r.getPlatform())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
