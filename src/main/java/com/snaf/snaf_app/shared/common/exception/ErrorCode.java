package com.snaf.snaf_app.shared.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    // ── System ──────────────────────────────────────────────────
    INTERNAL_SERVER_ERROR("internal_server_error", HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi hệ thống"),
    VALIDATION_ERROR     ("validation_error",      HttpStatus.BAD_REQUEST,           "Dữ liệu không hợp lệ"),
    INVALID_FORMAT       ("invalid_format",        HttpStatus.BAD_REQUEST,           "Sai định dạng JSON"),
    API_NOT_FOUND        ("api_not_found",         HttpStatus.NOT_FOUND,             "Endpoint không tồn tại"),
    METHOD_NOT_ALLOWED   ("method_not_allowed",    HttpStatus.METHOD_NOT_ALLOWED,    "HTTP method không hỗ trợ"),
    TOO_MANY_REQUESTS    ("too_many_requests",     HttpStatus.TOO_MANY_REQUESTS,     "Quá nhiều yêu cầu"),
    RESOURCE_NOT_FOUND   ("resource_not_found",    HttpStatus.NOT_FOUND,             "Tài nguyên không tồn tại"),
    MAINTENANCE          ("maintenance",           HttpStatus.SERVICE_UNAVAILABLE,   "Hệ thống đang bảo trì"),

    // ── Auth ────────────────────────────────────────────────────
    UNAUTHENTICATED      ("unauthenticated",       HttpStatus.UNAUTHORIZED,  "Chưa đăng nhập"),
    INVALID_CREDENTIALS  ("invalid_credentials",   HttpStatus.UNAUTHORIZED,  "Email hoặc mật khẩu không đúng"),
    FORBIDDEN            ("forbidden",             HttpStatus.FORBIDDEN,     "Không có quyền"),
    TOKEN_INVALID        ("token_invalid",         HttpStatus.UNAUTHORIZED,  "Token không hợp lệ"),
    TOKEN_EXPIRED        ("token_expired",         HttpStatus.UNAUTHORIZED,  "Token hết hạn"),

    // ── Account ─────────────────────────────────────────────────
    ACCOUNT_NOT_FOUND    ("account_not_found",     HttpStatus.NOT_FOUND, "Tài khoản không tồn tại"),
    ACCOUNT_EXISTS       ("account_exists",        HttpStatus.CONFLICT,  "Email đã được đăng ký"),
    ACCOUNT_LOCKED       ("account_locked",        HttpStatus.FORBIDDEN, "Tài khoản bị khóa"),
    ACCOUNT_NOT_VERIFIED ("account_not_verified",  HttpStatus.FORBIDDEN, "Email chưa được xác thực"),
    ACCOUNT_ALREADY_VERIFIED("account_already_verified", HttpStatus.CONFLICT, "Email đã được xác thực"),
    OTP_INVALID          ("otp_invalid",           HttpStatus.BAD_REQUEST, "Mã OTP không đúng"),
    OTP_EXPIRED          ("otp_expired",           HttpStatus.BAD_REQUEST, "Mã OTP đã hết hạn");


    private final String code;
    private final HttpStatus status;
    private final String message;

    ErrorCode(String code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}
