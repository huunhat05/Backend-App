package com.snaf.snaf_app.shared.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ErrorCode {

    // ── System ──────────────────────────────────────────────────
    IDEMPOTENCY_CONFLICT("idempotency_conflict", HttpStatus.CONFLICT, "Idempotency-Key was already used with a different request"),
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
    GOOGLE_TOKEN_INVALID ("google_token_invalid",  HttpStatus.UNAUTHORIZED,  "Google ID token không hợp lệ"),
    GOOGLE_ACCOUNT_CONFLICT("google_account_conflict", HttpStatus.CONFLICT, "Tài khoản Google này đã được liên kết với một email khác trong hệ thống"),
    TOO_MANY_LOGIN_ATTEMPTS("too_many_login_attempts", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã đăng nhập sai quá nhiều lần, vui lòng thử lại sau 15 phút"),

    // ── Account ─────────────────────────────────────────────────
    ACCOUNT_NOT_FOUND    ("account_not_found",     HttpStatus.NOT_FOUND, "Tài khoản không tồn tại"),
    ACCOUNT_EXISTS       ("account_exists",        HttpStatus.CONFLICT,  "Email đã được đăng ký"),
    ACCOUNT_LOCKED       ("account_locked",        HttpStatus.FORBIDDEN, "Tài khoản bị khóa"),
    ACCOUNT_NOT_VERIFIED ("account_not_verified",  HttpStatus.FORBIDDEN, "Email chưa được xác thực"),
    ACCOUNT_ALREADY_VERIFIED("account_already_verified", HttpStatus.CONFLICT, "Email đã được xác thực"),
    OTP_INVALID          ("otp_invalid",           HttpStatus.BAD_REQUEST, "Mã OTP không đúng"),
    OTP_EXPIRED          ("otp_expired",           HttpStatus.BAD_REQUEST, "Mã OTP đã hết hạn"),
    CURRENT_PASSWORD_INCORRECT("current_password_incorrect", HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng"),

    // ── Profile / Nutrition (B1, B2) ───────────────────────────────
    INVALID_DATE         ("invalid_date",          HttpStatus.BAD_REQUEST, "Ngày không hợp lệ"),
    MEAL_NOT_FOUND        ("meal_not_found",        HttpStatus.NOT_FOUND, "Không tìm thấy bữa ăn"),
    MEAL_ITEM_NOT_FOUND   ("meal_item_not_found",   HttpStatus.NOT_FOUND, "Không tìm thấy món ăn"),

    // ── AI phân tích ảnh món ăn ────────────────────────────────────
    INVALID_IMAGE         ("invalid_image",         HttpStatus.BAD_REQUEST,          "Ảnh không hợp lệ (chỉ nhận JPEG/PNG/WEBP, tối đa 8MB)"),
    AI_NOT_CONFIGURED     ("ai_not_configured",     HttpStatus.SERVICE_UNAVAILABLE,  "Tính năng phân tích ảnh chưa được cấu hình"),
    AI_ANALYSIS_FAILED    ("ai_analysis_failed",    HttpStatus.BAD_GATEWAY,          "Không phân tích được ảnh, vui lòng thử lại"),
    AI_DAILY_LIMIT_EXCEEDED("ai_daily_limit_exceeded", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt phân tích ảnh hôm nay"),

    // ── Ảnh đính kèm đánh giá app ──────────────────────────────────
    REVIEW_IMAGE_LIMIT_EXCEEDED("review_image_limit_exceeded", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã tải lên quá nhiều ảnh đánh giá hôm nay, vui lòng thử lại vào ngày mai"),
    IMAGE_STORAGE_UNAVAILABLE("image_storage_unavailable", HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ lưu ảnh tạm thời không khả dụng, vui lòng thử lại sau"),

    // ── Hồ sơ chưa hoàn thiện (dùng chung cho các tính năng cần targets) ─────────
    PROFILE_INCOMPLETE    ("profile_incomplete",     HttpStatus.BAD_REQUEST,          "Vui lòng hoàn thiện hồ sơ sức khỏe trước"),

    // ── Gợi ý món còn thiếu (GET /nutrition/suggestions) ───────────────────────────
    AI_SUGGESTION_LIMIT_EXCEEDED("ai_suggestion_limit_exceeded", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt gợi ý món hôm nay"),

    // ── AI Coach (chat) ─────────────────────────────────────────────────────────
    AI_COACH_LIMIT_EXCEEDED("ai_coach_limit_exceeded", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt hỏi AI Coach hôm nay"),
    COACH_MESSAGE_INVALID  ("coach_message_invalid",   HttpStatus.BAD_REQUEST,        "Tin nhắn không hợp lệ"),
    COACH_MESSAGE_NOT_FOUND("coach_message_not_found", HttpStatus.NOT_FOUND,          "Không tìm thấy tin nhắn"),

    // ── Gói Pro ─────────────────────────────────────────────────────────────────
    PRO_REQUIRED          ("pro_required",          HttpStatus.FORBIDDEN, "Tính năng này dành cho gói Pro"),

    // ── Thanh toán (/billing) ───────────────────────────────────────────────────
    INVALID_BILLING_CYCLE ("invalid_billing_cycle", HttpStatus.BAD_REQUEST, "Chu kỳ gói không hợp lệ (MONTHLY hoặc YEARLY)"),
    PAYMENT_METHOD_UNSUPPORTED("payment_method_unsupported", HttpStatus.BAD_REQUEST, "Phương thức thanh toán chưa được hỗ trợ"),
    CHECKOUT_RATE_LIMITED ("checkout_rate_limited", HttpStatus.TOO_MANY_REQUESTS, "Bạn đã tạo quá nhiều đơn thanh toán, vui lòng thử lại sau"),
    CHECKOUT_NOT_FOUND    ("checkout_not_found",    HttpStatus.NOT_FOUND, "Không tìm thấy đơn thanh toán"),
    PAYMENT_NOT_CONFIGURED("payment_not_configured", HttpStatus.SERVICE_UNAVAILABLE, "Thanh toán chưa được cấu hình, vui lòng thử lại sau"),

    // ── Admin đối soát thanh toán (/admin/payments) ─────────────────────────────
    PAYMENT_ORDER_NOT_FOUND("payment_order_not_found", HttpStatus.NOT_FOUND, "Không tìm thấy đơn thanh toán"),
    PAYMENT_TRANSACTION_NOT_FOUND("payment_transaction_not_found", HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch"),
    TRANSACTION_ALREADY_RESOLVED("transaction_already_resolved", HttpStatus.CONFLICT, "Giao dịch đã được xử lý"),
    TRANSACTION_NOT_RESOLVABLE("transaction_not_resolvable", HttpStatus.CONFLICT, "Giao dịch này không cần/không thể xử lý theo cách này"),
    ORDER_ALREADY_PAID    ("order_already_paid",    HttpStatus.CONFLICT, "Đơn đã được thanh toán trước đó"),
    UNDERPAID_NOT_ACCEPTED("underpaid_not_accepted", HttpStatus.CONFLICT, "Số tiền giao dịch nhỏ hơn giá đơn — gửi acceptUnderpaid=true nếu vẫn muốn cấp Pro"),

    // ── Admin quản lý user (/admin/users) ──────────────────────────────────────
    CANNOT_LOCK_SELF      ("cannot_lock_self",      HttpStatus.BAD_REQUEST, "Không thể tự khóa tài khoản của chính mình"),

    // ── Admin chiến dịch marketing (/admin/campaigns) ─────────────────────────────
    CAMPAIGN_SLUG_TAKEN   ("campaign_slug_taken",   HttpStatus.CONFLICT,    "Slug chiến dịch đã tồn tại"),
    CAMPAIGN_NOT_FOUND    ("campaign_not_found",    HttpStatus.NOT_FOUND,   "Không tìm thấy chiến dịch");


    private final String code;
    private final HttpStatus status;
    private final String message;

    ErrorCode(String code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}
