package com.snaf.snaf_app.modules.auth.services;

public interface OtpService {

    /**
     * Sinh OTP, lưu vào Redis và check rate limit (chống spam gửi mail).
     *
     * @param type loại OTP, ví dụ "register", "reset_password"
     * @return mã OTP vừa sinh
     */
    String generateOtp(String type, String email);

    /**
     * Verify OTP: đúng thì xóa khỏi Redis (dùng 1 lần), sai/hết hạn thì throw.
     * Chống brute-force: nhập sai quá maxVerifyAttempts lần thì vô hiệu hóa OTP hiện tại,
     * buộc phải yêu cầu mã mới.
     */
    void verifyOtp(String type, String email, String otp);

    /**
     * Vô hiệu hóa OTP đang chờ (nếu có) + reset bộ đếm nhập sai, KHÔNG cần biết mã đúng.
     * Dùng khi email được xác thực qua đường khác (vd Google) trong lúc còn OTP "register"
     * đang chờ verify — OTP cũ (attacker/victim đều có thể đã thấy) không còn ý nghĩa nữa.
     * Idempotent — không có OTP nào đang chờ cũng không lỗi.
     */
    void invalidate(String type, String email);
}
