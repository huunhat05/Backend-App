package com.snaf.snaf_app.shared.common.util;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

/**
 * Khoảng ngày `from`/`to` (yyyy-MM-dd, NGÀY THEO GIỜ VN, gồm cả 2 đầu) cho các API admin dashboard.
 * Mặc định: đầu tháng hiện tại → hôm nay (VN), tối đa 366 ngày — cùng contract với /admin/ai-usage.
 *
 * DB có 2 loại mốc giờ nên trả cả 2 cách quy đổi (cận trên đều LOẠI TRỪ):
 *  - created_at/updated_at (BaseEntity) là giờ UTC naive (container chạy UTC) → fromUtc/toUtc;
 *  - paid_at/expires_at/starts_at... ghi bằng LocalDateTime.now(VN_ZONE) → fromVn/toVn.
 */
public record AdminDateRange(LocalDate from, LocalDate to) {

    private static final long MAX_RANGE_DAYS = 366;

    public static AdminDateRange parse(String rawFrom, String rawTo) {
        LocalDate from = isBlank(rawFrom) ? DateUtils.today().withDayOfMonth(1) : parseIsoDate(rawFrom);
        LocalDate to = isBlank(rawTo) ? DateUtils.today() : parseIsoDate(rawTo);
        if (from.isAfter(to)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "`from` phải trước hoặc bằng `to`");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Khoảng thời gian tối đa 366 ngày");
        }
        return new AdminDateRange(from, to);
    }

    /** Kỳ liền trước cùng độ dài (vd 01–15/10 → 16–30/09) — để so sánh tăng/giảm. */
    public AdminDateRange previous() {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return new AdminDateRange(from.minusDays(days), from.minusDays(1));
    }

    public LocalDateTime fromUtc() {
        return toUtc(from);
    }

    public LocalDateTime toUtc() {
        return toUtc(to.plusDays(1));
    }

    public LocalDateTime fromVn() {
        return from.atStartOfDay();
    }

    public LocalDateTime toVn() {
        return to.plusDays(1).atStartOfDay();
    }

    /** 00:00 ngày `date` giờ VN quy đổi sang UTC naive (khớp cách BaseEntity ghi created_at). */
    public static LocalDateTime toUtc(LocalDate date) {
        return date.atStartOfDay(DateUtils.VN_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** Mốc giờ VN naive → UTC naive. */
    public static LocalDateTime vnToUtc(LocalDateTime vn) {
        return vn.atZone(DateUtils.VN_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static LocalDate parseIsoDate(String raw) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Định dạng ngày không hợp lệ (yyyy-MM-dd)");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
