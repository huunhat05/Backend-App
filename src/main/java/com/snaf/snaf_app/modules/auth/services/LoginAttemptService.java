package com.snaf.snaf_app.modules.auth.services;

/**
 * Throttle đăng nhập sai theo email (B5) — chống brute-force / credential-stuffing trên
 * /login. Đếm theo email đã chuẩn hoá (lowercase/trim), tính cả email không tồn tại (không
 * phân biệt để tránh lộ email nào đã đăng ký qua tốc độ chặn khác nhau).
 *
 * Chỉ chặn TẠM THỜI (Redis, tự hết hạn sau cửa sổ thời gian) — KHÔNG bao giờ set
 * {@code AccountStatus.LOCKED}, đó là trạng thái khoá vĩnh viễn của tài khoản, khác hẳn
 * throttle tạm thời này.
 */
public interface LoginAttemptService {

    /**
     * Email này có đang bị chặn do đăng nhập sai quá nhiều lần gần đây không.
     * Phải được gọi TRƯỚC khi so khớp password — khi đang bị chặn, không được kiểm tra
     * password nữa (kể cả đúng), tránh lộ thông tin qua timing và đúng tinh thần "khoá tạm".
     */
    boolean isBlocked(String email);

    /**
     * Ghi nhận 1 lần đăng nhập thất bại (sai password HOẶC email không tồn tại — như nhau).
     * Đạt ngưỡng thì {@link #isBlocked} sẽ trả về true cho tới khi cửa sổ thời gian hết hạn.
     */
    void recordFailure(String email);

    /**
     * Đăng nhập thành công → xoá bộ đếm thất bại (mở lại đầy đủ số lượt thử cho lần sau).
     * Idempotent — không có gì để xoá cũng không lỗi.
     */
    void resetOnSuccess(String email);
}
