package com.snaf.snaf_app.modules.review.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.review.dto.request.SubmitReviewRequest;
import com.snaf.snaf_app.modules.review.dto.response.ReviewImage;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewSummaryResponse;
import com.snaf.snaf_app.modules.review.entity.AppReview;
import com.snaf.snaf_app.modules.review.repository.AppReviewRepository;
import com.snaf.snaf_app.modules.review.services.ReviewService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import com.snaf.snaf_app.shared.common.util.AdminDateRange;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import com.snaf.snaf_app.shared.infrastructure.storage.ImageStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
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
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_IMAGES = 3;
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final long MAX_IMAGE_UPLOADS_PER_DAY = 20;
    private static final LocalDateTime ALL_TIME_FROM = LocalDateTime.of(2000, 1, 1, 0, 0);
    private static final LocalDateTime ALL_TIME_TO = LocalDateTime.of(2100, 1, 1, 0, 0);

    private final AppReviewRepository reviewRepository;
    private final AccountRepository accountRepository;
    private final ImageStorageService imageStorageService;
    private final AiDailyQuota aiDailyQuota;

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
        List<String> removedKeys = List.of();
        if (request.getImageKeys() != null) {
            List<String> before = review.getImageKeys() == null ? List.of() : review.getImageKeys();
            List<String> after = resolveImageKeys(accountId, before, request.getImageKeys());
            Set<String> kept = new HashSet<>(after);
            removedKeys = before.stream().filter(k -> !kept.contains(k)).toList();
            review.setImageKeys(after);
        }
        AppReview saved = reviewRepository.saveAndFlush(review);
        deleteAfterCommit(removedKeys);
        return toResponse(saved, null);
    }

    @Override
    public ReviewImage uploadImage(UUID accountId, MultipartFile image) {
        if (image == null || image.isEmpty() || image.getSize() > MAX_IMAGE_BYTES) {
            throw new ApiException(ErrorCode.INVALID_IMAGE, "Ảnh không hợp lệ (chỉ nhận JPEG/PNG/WEBP, tối đa 5MB)");
        }
        byte[] bytes;
        try {
            bytes = image.getBytes();
        } catch (IOException ex) {
            log.warn("Không đọc được file ảnh đánh giá upload: {}", ex.getMessage());
            throw new ApiException(ErrorCode.INVALID_IMAGE, "Ảnh không hợp lệ (chỉ nhận JPEG/PNG/WEBP, tối đa 5MB)");
        }
        String mimeType = sniffMimeType(bytes);
        if (mimeType == null) {
            throw new ApiException(ErrorCode.INVALID_IMAGE, "Ảnh không hợp lệ (chỉ nhận JPEG/PNG/WEBP, tối đa 5MB)");
        }
        // Storage tắt thì khỏi tốn lượt của user.
        if (!imageStorageService.isEnabled()) {
            throw new ApiException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
        }

        String dailyKey = RedisKeys.reviewImageDailyKey(accountId.toString(), DateUtils.today().toString());
        aiDailyQuota.checkAndIncrement(dailyKey, MAX_IMAGE_UPLOADS_PER_DAY, ErrorCode.REVIEW_IMAGE_LIMIT_EXCEEDED);
        String key = imageStorageService.uploadTemp(accountId, bytes, mimeType);
        if (key == null) {
            // Upload lỗi → hoàn lại lượt, user không mất lượt oan.
            aiDailyQuota.release(dailyKey);
            throw new ApiException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
        }
        return new ReviewImage(key, imageStorageService.presignGet(key));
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

    private ReviewResponse toResponse(AppReview r, Account account) {
        return ReviewResponse.builder()
                .id(r.getId())
                .accountId(r.getAccountId())
                .email(account != null ? account.getEmail() : null)
                .fullName(account != null ? account.getFullName() : null)
                .rating(r.getRating())
                .comment(r.getComment())
                .appVersion(r.getAppVersion())
                .platform(r.getPlatform())
                .images(toImages(r.getImageKeys()))
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }

    /**
     * Danh sách key CUỐI CÙNG của review: mỗi key phải là ảnh đang có của review này (reviews/{accountId}/…)
     * hoặc ảnh tạm của chính account (tmp/{accountId}/…) — chặn dùng key của người khác. Key tmp được
     * promote sang reviews/; promote lỗi thì dọn các ảnh đã promote và báo lỗi, không lặng lẽ bỏ ảnh.
     */
    private List<String> resolveImageKeys(UUID accountId, List<String> current, List<String> requested) {
        if (requested.size() > MAX_IMAGES) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Tối đa " + MAX_IMAGES + " ảnh");
        }
        String reviewPrefix = "reviews/" + accountId + "/";
        String tmpPrefix = "tmp/" + accountId + "/";
        Set<String> seen = new HashSet<>();
        for (String key : requested) {
            if (isBlank(key) || !seen.add(key)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "imageKeys trống hoặc bị trùng");
            }
            boolean ownReview = key.startsWith(reviewPrefix) && current.contains(key);
            boolean ownTmp = key.startsWith(tmpPrefix) && key.indexOf('/', tmpPrefix.length()) < 0
                    && !key.contains("..");
            if (!ownReview && !ownTmp) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, "imageKeys chứa ảnh không hợp lệ");
            }
        }

        List<String> result = new ArrayList<>();
        List<String> promoted = new ArrayList<>();
        for (String key : requested) {
            if (key.startsWith(tmpPrefix)) {
                String newKey = imageStorageService.promote(accountId, key, "reviews");
                if (newKey == null) {
                    promoted.forEach(imageStorageService::delete);
                    throw new ApiException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
                }
                promoted.add(newKey);
                result.add(newKey);
            } else {
                result.add(key);
            }
        }
        return result;
    }

    /** Xóa ảnh R2 SAU khi commit (rollback thì giữ nguyên ảnh) — best-effort. */
    private void deleteAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            keys.forEach(imageStorageService::delete);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(imageStorageService::delete);
            }
        });
    }

    private List<ReviewImage> toImages(List<String> keys) {
        if (keys == null) {
            return List.of();
        }
        return keys.stream().map(k -> new ReviewImage(k, imageStorageService.presignGet(k))).toList();
    }

    /** Nhận dạng loại ảnh theo magic bytes — không tin Content-Type client gửi. */
    static String sniffMimeType(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
