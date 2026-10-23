package com.snaf.snaf_app.shared.infrastructure.caches.keys;

public class RedisKeys {

    private RedisKeys(){}

//    Key for refreshToken (token đang sống) → value: "accountId:familyId"
    public static String refreshTokenKey(String tokenHashed) {
        return "refreshToken:" + tokenHashed;
    }

//    Token đã rotate (đã dùng 1 lần) → value: familyId.
//    Dùng để phát hiện replay: token "đã dùng" mà bị dùng lại → token bị trộm → revoke cả family
    public static String refreshTokenUsedKey(String tokenHashed) {
        return "refreshToken:used:" + tokenHashed;
    }

//    Family của refresh token (1 family = 1 lần login, rotate giữ nguyên family)
//    → value: hash của token đang sống trong family (mỗi family chỉ có 1 token sống)
    public static String refreshTokenFamilyKey(String familyId) {
        return "refreshToken:family:" + familyId;
    }

//    Blacklist access token khi logout (key theo hash, TTL = thời gian sống còn lại của token)
    public static String accessTokenBlacklistKey(String tokenHashed) {
        return "accessToken:blacklist:" + tokenHashed;
    }

//    Key for OTP code
    public static String otpCodeKey(String type, String email) {
        return "otp: "+ type.toLowerCase()  +": " + email.toLowerCase();
    }

//    counter for OTP code generation to prevent abuse
    public static String otpRateLimitKey(String email) {
        return "rate:otp:" + email.toLowerCase();
    }

//    counter for failed OTP verify attempts to prevent brute-force
    public static String otpVerifyAttemptKey(String type, String email) {
        return "rate:otp-verify:" + type.toLowerCase() + ":" + email.toLowerCase();
    }

//    Cooldown ngắn giữa 2 lần gửi OTP liên tiếp (chống spam email dồn dập trong vài giây,
//    độc lập với giới hạn theo giờ ở otpRateLimitKey) — B4
    public static String otpCooldownKey(String type, String email) {
        return "cooldown:otp:" + type.toLowerCase() + ":" + email.toLowerCase();
    }

//    Đếm số lần login sai liên tiếp theo email (chống brute-force / credential-stuffing) — B5.
//    Tính cả email không tồn tại (không phân biệt để tránh lộ email nào đã đăng ký).
    public static String loginAttemptKey(String email) {
        return "rate:login-attempt:" + email.toLowerCase();
    }

//    Set các familyId refresh-token đang sống của 1 account — dùng để revoke TOÀN BỘ session
//    của account đó (reset-password, B2/B3) mà không cần biết từng raw token.
    public static String refreshTokenAccountKey(String accountId) {
        return "refreshToken:account:" + accountId;
    }

//    Đếm số lần gọi /meals/analyze (AI phân tích ảnh) của 1 account trong 1 ngày (theo ngày
//    Asia/Ho_Chi_Minh) — chống lạm dụng chi phí Gemini. accountId đã là chuỗi UUID, date dạng
//    yyyy-MM-dd (LocalDate.toString()).
    public static String aiAnalyzeDailyKey(String accountId, String date) {
        return "ai:analyze:" + accountId + ":" + date;
    }

//    Kết quả AI theo SHA-256(model + prompt + bytes ảnh) — nằm ở Redis cache (LRU), mất cũng không sao.
    public static String aiAnalyzeResultKey(String hash) {
        return "ai:analyze:result:" + hash;
    }

//    Đếm số lần gọi GET /nutrition/suggestions (gợi ý món) của 1 account/ngày (VN) — chống lạm
//    dụng chi phí Gemini. Cache hit KHÔNG tăng counter này (xem NutritionSuggestionService).
    public static String aiSuggestionDailyKey(String accountId, String date) {
        return "ai:suggestion:" + accountId + ":" + date;
    }

//    Kết quả gợi ý món — cache THEO USER (gợi ý tham khảo nhật ký của chính người đó) theo
//    SHA-256(model + promptHash + accountId + goal + mealType + remaining + nhật ký của ngày).
    public static String aiSuggestionResultKey(String hash) {
        return "ai:suggestion:result:" + hash;
    }

//    Đếm số lần gọi POST /coach/messages (AI Coach) của 1 account/ngày (VN).
    public static String aiCoachDailyKey(String accountId, String date) {
        return "ai:coach:" + accountId + ":" + date;
    }

//    Đếm số đơn thanh toán MỚI 1 account tạo trong cửa sổ 1 giờ (POST /billing/checkout) —
//    chống spam tạo đơn. Tái sử dụng đơn PENDING cũ không tăng counter.
    public static String checkoutRateLimitKey(String accountId) {
        return "rate:checkout:" + accountId;
    }

//    Đếm số ảnh đánh giá app (POST /reviews/me/images) 1 account upload trong 1 ngày (VN) — chống
//    spam dung lượng R2. Dùng chung TTL_AI_DAILY_COUNTER.
    public static String reviewImageDailyKey(String accountId, String date) {
        return "review:image:" + accountId + ":" + date;
    }

    public static final long TTL_CHECKOUT_RATE_LIMIT  = 60 * 60L;        // 1 giờ
    public static final long TTL_REFRESH_TOKEN        = 14 * 24 * 3600L; // 14 ngày
    public static final long TTL_OTP                   = 5 * 60L;         // 5 phút
    public static final long TTL_OTP_RATE_LIMIT         = 60 * 60L;       // 1 giờ
    public static final long TTL_OTP_RESEND_COOLDOWN   = 60L;             // 60 giây giữa 2 lần gửi OTP
    public static final long TTL_LOGIN_ATTEMPT_WINDOW  = 15 * 60L;        // 15 phút
    public static final long TTL_AI_ANALYZE_DAILY      = 26 * 3600L;      // 26h — dư qua nửa đêm VN vẫn còn đếm
    public static final long TTL_AI_ANALYZE_RESULT     = 7 * 24 * 3600L;  // 7 ngày
    /** Dùng chung cho mọi counter hạn mức AI/ngày (analyze/suggestion/coach) — xem AiDailyQuota. */
    public static final long TTL_AI_DAILY_COUNTER       = 26 * 3600L;      // 26h — dư qua nửa đêm VN vẫn còn đếm
    public static final long TTL_AI_SUGGESTION_RESULT   = 24 * 3600L;      // 24h (xem contract mục 2)

}
