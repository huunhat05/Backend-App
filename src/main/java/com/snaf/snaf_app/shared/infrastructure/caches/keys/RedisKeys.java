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

    public static final long TTL_REFRESH_TOKEN   = 14 * 24 * 3600L; // 14 ngày
    public static final long TTL_OTP             = 5 * 60L;         // 5 phút
    public static final long TTL_OTP_RATE_LIMIT  = 60 * 60L;        // 1 giờ

}
