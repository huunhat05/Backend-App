package com.snaf.snaf_app.shared.infrastructure.security;

import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * Filter kiểm tra trạng thái bảo trì từ Flagsmith trước khi request đến JWT filter.
 *
 * Quy tắc:
 * 1. /actuator/health và /actuator/health/** luôn cho qua (Docker healthcheck không bị ảnh hưởng).
 * 2. Thẩm quyền bảo trì = TOGGLE "Enabled" của feature "maintenance_mode" trên Flagsmith
 *    (đọc qua {@link MaintenanceState}). JSON value chỉ chứa message + allow_login.
 * 3. Khi bảo trì BẬT:
 *    - /api/v1/admin/** cho qua (đã ADMIN-only bằng @PreAuthorize, user thường vẫn nhận 403).
 *    - GET /api/v1/billing/checkout/{id} cho qua (màn QR poll trạng thái thanh toán; webhook SePay
 *      đã được miễn trừ nên đơn vẫn lên PAID). POST/DELETE checkout vẫn bị chặn.
 *    - /api/v1/auth/login, /refresh, /me, /logout cho qua filter để ADMIN dùng được. Filter chạy
 *      trước JWT nên chưa biết role → AuthServiceImpl chặn non-ADMIN bằng ApiException MAINTENANCE
 *      (503) ở login/refresh/me. Riêng login: allow_login=true → user thường vẫn đăng nhập được.
 *      Logout luôn thành công (chỉ thu hồi token).
 *    - Các path auth khác (google, register, forgot-password...) và mọi request còn lại → 503 với
 *      message từ config (hoặc message mặc định của ErrorCode).
 *    - Nếu config null (Flagsmith lỗi khi toggle đã ON) → message mặc định, coi allow_login=false.
 * 4. Fail-safe: nếu Flagsmith không đạt được → KHÔNG chặn,
 *    app tiếp tục hoạt động bình thường. MaintenanceFilter không bao giờ trả 500.
 */
@Component
@RequiredArgsConstructor
public class MaintenanceFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final String ADMIN_PATTERN = "/api/v1/admin/**";
    private static final String CHECKOUT_STATUS_PATTERN = "/api/v1/billing/checkout/*";

    /**
     * Endpoint auth cho qua filter khi bảo trì để ADMIN vẫn đăng nhập/duy trì phiên được.
     * Filter chưa biết role nên chỉ cho qua; AuthServiceImpl mới chặn non-ADMIN (503 MAINTENANCE).
     * Cố ý KHÔNG gồm /google, /register, /verify-otp, /resend-otp, /forgot-password,
     * /reset-password, /change-password: admin đăng nhập bằng email + mật khẩu nên không cần,
     * và mở thêm chỉ làm tăng bề mặt cho user thường trong lúc bảo trì.
     */
    private static final String[] AUTH_PASSTHROUGH_PATHS = {
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/me",
            "/api/v1/auth/logout",
    };

    /**
     * Các endpoint public chỉ đọc được miễn trừ khỏi chặn 503 ngay cả khi bảo trì BẬT.
     * Lý do: client cần đọc được force_update và thông báo bảo trì trong thời gian downtime
     * — chặn những endpoint này sẽ khiến app không lấy được thông tin cần hiển thị cho user.
     */
    private static final String[] READ_ONLY_PUBLIC_PATHS = {
            "/api/v1/app/update-config",
            "/api/v1/app/announcement",
            "/api/v1/app/status",
            // Webhook SePay: tiền user đã chuyển vẫn phải được ghi nhận/cấp Pro khi đang bảo trì
            // (SePay chỉ retry tối đa 7 lần/5 giờ, chặn 503 lâu có thể làm mất giao dịch).
            "/api/v1/billing/webhooks/sepay",
            // Link chiến dịch đã phát hành: vẫn redirect khi bảo trì (người xem không được thấy trang lỗi 503).
            "/api/v1/l/*",
            "/l/*",
    };

    private final MaintenanceState maintenanceState;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String uri = request.getRequestURI();

        // Luôn cho qua actuator health (Docker healthcheck phải hoạt động dù đang bảo trì)
        if (PATH_MATCHER.match("/actuator/health", uri)
                || PATH_MATCHER.match("/actuator/health/**", uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Cho qua các endpoint config public chỉ đọc (xem READ_ONLY_PUBLIC_PATHS)
        for (String exemptPath : READ_ONLY_PUBLIC_PATHS) {
            if (PATH_MATCHER.match(exemptPath, uri)) {
                filterChain.doFilter(request, response);
                return;
            }
        }

        // Admin API: đã ADMIN-only bằng @PreAuthorize → cho qua
        if (PATH_MATCHER.match(ADMIN_PATTERN, uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Chỉ GET trạng thái checkout (màn QR poll "thanh toán thành công")
        if (HttpMethod.GET.matches(request.getMethod()) && PATH_MATCHER.match(CHECKOUT_STATUS_PATTERN, uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Fail-safe nằm trong MaintenanceState: lỗi Flagsmith → active=false
        MaintenanceState.Snapshot state = maintenanceState.current();

        // Toggle TẮT → cho qua hết
        if (!state.active()) {
            filterChain.doFilter(request, response);
            return;
        }

        // Toggle BẬT — auth passthrough: non-ADMIN bị chặn ở tầng service (xem AUTH_PASSTHROUGH_PATHS)
        for (String authPath : AUTH_PASSTHROUGH_PATHS) {
            if (PATH_MATCHER.match(authPath, uri)) {
                filterChain.doFilter(request, response);
                return;
            }
        }

        // Chặn với 503 — message từ config hoặc mặc định nếu config null
        writeMaintenance(request, response, state.message());
    }

    private void writeMaintenance(HttpServletRequest request,
                                  HttpServletResponse response,
                                  String configMessage) throws IOException {
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        String message = (configMessage != null && !configMessage.isBlank())
                ? configMessage
                : ErrorCode.MAINTENANCE.getMessage();

        ApiResponse<Void> body = ApiResponse.<Void>builder()
                .code(ErrorCode.MAINTENANCE.getCode())
                .message(message)
                .timestamp(LocalDateTime.now())
                .path(request.getRequestURI())
                .build();

        objectMapper.writeValue(response.getWriter(), body);
    }
}
