package com.snaf.snaf_app.modules.coach.services;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tìm các NGÀY mà người dùng nhắc tới trong tin nhắn gửi AI Coach ("ngày 19", "19/9",
 * "ngày 3 tháng 10", "hôm qua", "thứ 6 tuần trước"...) để service nạp thêm nhật ký của đúng
 * những ngày đó vào context — nếu không, Coach chỉ biết hôm nay + 7 ngày gần nhất và sẽ trả
 * lời "chưa có dữ liệu" cho ngày cũ hơn dù người dùng có ghi.
 *
 * Class THUẦN (không Spring/DB). Chỉ trả ngày TRONG QUÁ KHỨ (trước hôm nay): ngày thiếu
 * tháng/năm được hiểu là lần gần nhất đã qua. Nhận nhầm (vd "1/2 chén cơm" → 1/2) chỉ làm
 * context dư một ngày, không gây sai — nên ưu tiên bắt được hơn là bắt thật chặt.
 */
public final class CoachDateParser {

    /** Giới hạn số ngày nạp thêm cho 1 tin nhắn — giữ prompt gọn. */
    public static final int MAX_DATES = 3;

    private static final String SEP = "\\s*[/\\-.]\\s*";

    /** Từ chỉ khẩu phần đứng sau phân số ("1/2 chén cơm") — khi đó "1/2" không phải ngày. */
    private static final String PORTION_UNITS =
            "chén|bát|ly|cốc|muỗng|thìa|quả|trái|củ|cái|miếng|phần|ổ|hộp|gói|lát|đĩa|dĩa|tô|kg|gram|lít";

    /** 19/9, 19-09, 19/9/2026 */
    private static final Pattern DAY_MONTH = Pattern.compile(
            "(?<!\\d)(\\d{1,2})" + SEP + "(\\d{1,2})(?:" + SEP + "(\\d{4}))?(?!\\d)"
                    + "(?!\\s*(?:" + PORTION_UNITS + ")(?!\\p{L}))");

    /** ngày 19 tháng 9 [năm 2026] */
    private static final Pattern DAY_THANG_MONTH = Pattern.compile(
            "(?:ngày|mùng|mồng)?\\s*(\\d{1,2})\\s+tháng\\s+(\\d{1,2})(?:\\s+năm\\s+(\\d{4}))?");

    /** "ngày 19" đứng một mình (không kèm tháng). */
    private static final Pattern DAY_ONLY = Pattern.compile(
            "(?:ngày|mùng|mồng)\\s+(\\d{1,2})(?!\\s*[\\d/\\-.])(?!\\s+tháng)");

    private static final Pattern WEEKDAY = Pattern.compile(
            "(chủ nhật|thứ\\s*(?:[2-7]|hai|ba|tư|năm|sáu|bảy))(\\s+tuần\\s+(?:trước|rồi|vừa rồi))?");

    private static final Map<String, DayOfWeek> WEEKDAYS = Map.ofEntries(
            Map.entry("2", DayOfWeek.MONDAY), Map.entry("hai", DayOfWeek.MONDAY),
            Map.entry("3", DayOfWeek.TUESDAY), Map.entry("ba", DayOfWeek.TUESDAY),
            Map.entry("4", DayOfWeek.WEDNESDAY), Map.entry("tư", DayOfWeek.WEDNESDAY),
            Map.entry("5", DayOfWeek.THURSDAY), Map.entry("năm", DayOfWeek.THURSDAY),
            Map.entry("6", DayOfWeek.FRIDAY), Map.entry("sáu", DayOfWeek.FRIDAY),
            Map.entry("7", DayOfWeek.SATURDAY), Map.entry("bảy", DayOfWeek.SATURDAY));

    private CoachDateParser() {
    }

    /** Các ngày quá khứ được nhắc tới, theo thứ tự xuất hiện, tối đa {@link #MAX_DATES}. */
    public static List<LocalDate> extract(String message, LocalDate today) {
        if (message == null || message.isBlank()) {
            return List.of();
        }
        // NFC: bàn phím/hệ điều hành có thể gửi dấu tiếng Việt dạng tổ hợp → regex chữ có dấu không khớp.
        String text = Normalizer.normalize(message, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        Set<LocalDate> found = new LinkedHashSet<>();

        if (text.contains("hôm qua")) {
            found.add(today.minusDays(1));
        }
        if (text.contains("hôm kia")) {
            found.add(today.minusDays(2));
        }

        Matcher m = DAY_THANG_MONTH.matcher(text);
        while (m.find()) {
            add(found, resolve(integer(m.group(1)), integer(m.group(2)), integer(m.group(3)), today), today);
        }
        m = DAY_MONTH.matcher(text);
        while (m.find()) {
            add(found, resolve(integer(m.group(1)), integer(m.group(2)), integer(m.group(3)), today), today);
        }
        m = DAY_ONLY.matcher(text);
        while (m.find()) {
            add(found, resolveDayOnly(integer(m.group(1)), today), today);
        }
        m = WEEKDAY.matcher(text);
        while (m.find()) {
            add(found, resolveWeekday(m.group(1), m.group(2) != null, today), today);
        }

        List<LocalDate> result = new ArrayList<>(found);
        return result.size() > MAX_DATES ? result.subList(0, MAX_DATES) : result;
    }

    private static void add(Set<LocalDate> found, LocalDate date, LocalDate today) {
        if (date != null && date.isBefore(today)) {
            found.add(date);
        }
    }

    /** Thiếu năm → năm nay; nếu rơi vào tương lai thì lùi về năm trước. */
    private static LocalDate resolve(Integer day, Integer month, Integer year, LocalDate today) {
        if (day == null || month == null) {
            return null;
        }
        try {
            if (year != null) {
                return LocalDate.of(year, month, day);
            }
            LocalDate date = LocalDate.of(today.getYear(), month, day);
            return date.isAfter(today) ? LocalDate.of(today.getYear() - 1, month, day) : date;
        } catch (DateTimeException ex) {
            return null; // 31/2, tháng 13...
        }
    }

    /** "ngày 19" khi hôm nay là 12 → 19 của tháng trước (lần gần nhất đã qua). */
    private static LocalDate resolveDayOnly(Integer day, LocalDate today) {
        if (day == null || day < 1 || day > 31) {
            return null;
        }
        if (day == today.getDayOfMonth()) {
            return today; // chính là hôm nay — bị loại ở add() vì đã có mục HÔM NAY
        }
        YearMonth month = YearMonth.from(today);
        if (day > today.getDayOfMonth()) {
            month = month.minusMonths(1);
        }
        // "ngày 31" mà tháng trước chỉ có 30 ngày → lùi tiếp tới tháng gần nhất có ngày đó.
        for (int i = 0; i < 3; i++, month = month.minusMonths(1)) {
            if (month.isValidDay(day)) {
                return month.atDay(day);
            }
        }
        return null;
    }

    private static LocalDate resolveWeekday(String token, boolean lastWeek, LocalDate today) {
        DayOfWeek dow = token.startsWith("chủ")
                ? DayOfWeek.SUNDAY
                : WEEKDAYS.get(token.replaceFirst("^thứ\\s*", ""));
        if (dow == null) {
            return null;
        }
        if (lastWeek) {
            // Tuần trước = tuần (Thứ 2 → CN) liền trước tuần chứa hôm nay.
            LocalDate mondayThisWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return mondayThisWeek.minusWeeks(1).with(TemporalAdjusters.nextOrSame(dow));
        }
        return today.with(TemporalAdjusters.previous(dow));
    }

    private static Integer integer(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
