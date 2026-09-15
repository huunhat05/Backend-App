package com.snaf.snaf_app.shared.common.util;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

/**
 * Helper ngày dùng chung cho B1 (hồ sơ sức khỏe/cân nặng) và B2 (nhật ký bữa ăn).
 *
 * "Hôm nay" của server luôn tính theo zone Asia/Ho_Chi_Minh (KHÔNG dùng zone mặc định
 * của JVM/OS) — đúng theo quy ước chung trong contract, để tuổi/ngày hợp lệ nhất quán
 * bất kể server host đặt ở zone nào.
 *
 * Param `date` dạng query/path (vd GET /nutrition?date=, PUT /weights/{date}) PHẢI nhận
 * dưới dạng String thô ở controller rồi parse thủ công qua đây — KHÔNG dùng @PathVariable/
 * @RequestParam LocalDate (Spring tự convert): sai định dạng sẽ ném
 * MethodArgumentTypeMismatchException, không map ra đúng mã lỗi invalid_date theo contract.
 */
public final class DateUtils {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** Mốc dưới của phạm vi ngày hợp lệ cho weight_logs/meals (B1/B2). */
    public static final LocalDate MIN_ALLOWED_DATE = LocalDate.of(2020, 1, 1);

    private DateUtils() {
    }

    /** "Hôm nay" theo zone server (Asia/Ho_Chi_Minh). */
    public static LocalDate today() {
        return LocalDate.now(VN_ZONE);
    }

    /**
     * Parse `date` từ query/path param (chuỗi thô) → LocalDate.
     * Sai định dạng (không phải yyyy-MM-dd hợp lệ) → 400 invalid_date.
     */
    public static LocalDate parseDateParam(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
    }

    /**
     * Validate phạm vi ngày hợp lệ cho weight_logs/meals: không trước 2020-01-01,
     * không sau hôm nay + 1 ngày. Sai phạm vi → 400 invalid_date (giống lỗi parse).
     */
    public static void validateRange(LocalDate date) {
        if (date == null) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
        LocalDate today = today();
        if (date.isBefore(MIN_ALLOWED_DATE) || date.isAfter(today.plusDays(1))) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
    }

    /** parseDateParam + validateRange gộp lại — dùng cho hầu hết các nơi nhận `date` từ param. */
    public static LocalDate parseAndValidate(String raw) {
        LocalDate date = parseDateParam(raw);
        validateRange(date);
        return date;
    }
}
