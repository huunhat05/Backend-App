package com.snaf.snaf_app.modules.billing.util;

import java.security.SecureRandom;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mã đơn "SNAF" + 8 ký tự ngẫu nhiên (SecureRandom) từ bảng chữ không dễ nhầm (bỏ 0/O, 1/I/L)
 * — user có thể phải gõ tay nội dung CK. Nội dung CK = "SEVQR " + mã đơn (VietinBank cá nhân
 * qua SePay bắt buộc nội dung chứa SEVQR để SePay định tuyến giao dịch).
 */
public final class OrderCodes {

    public static final String PREFIX = "SNAF";
    public static final String TRANSFER_NOTE_PREFIX = "SEVQR ";
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int RANDOM_LENGTH = 8;
    private static final Pattern CODE_PATTERN = Pattern.compile("SNAF[A-Z0-9]{8}", Pattern.CASE_INSENSITIVE);
    private static final SecureRandom RANDOM = new SecureRandom();

    private OrderCodes() {
    }

    public static String generate() {
        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    public static String transferNote(String orderCode) {
        return TRANSFER_NOTE_PREFIX + orderCode;
    }

    /**
     * Các mã đơn ứng viên tìm thấy trong 1 chuỗi (code/content/description của webhook), theo thứ
     * tự xuất hiện, đã viết hoa. Ngân hàng có thể đổi hoa/thường, chèn/bỏ khoảng trắng, gạch
     * ngang → thử thêm 1 lượt sau khi bỏ khoảng trắng/gạch/chấm/gạch dưới.
     */
    public static Set<String> extractCandidates(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text == null || text.isBlank()) return result;
        collect(text, result);
        collect(text.replaceAll("[\\s\\-_.]+", ""), result);
        return result;
    }

    private static void collect(String text, Set<String> out) {
        Matcher m = CODE_PATTERN.matcher(text);
        while (m.find()) {
            out.add(m.group().toUpperCase(Locale.ROOT));
        }
    }
}
