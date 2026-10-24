package com.snaf.snaf_app.shared.infrastructure.security;

import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.FlagsmithService;
import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 *    (isFeatureEnabled). JSON value chỉ chứa message + allow_login.
 * 3. Khi bảo trì BẬT:
 *    - Nếu allow_login=true → cho phép /api/v1/auth/login.
 *    - Mọi request còn lại → trả 503 với message từ config (hoặc message mặc định của ErrorCode).
 *    - Nếu getValue trả null (Flagsmith lỗi khi toggle đã ON) → dùng message mặc định, coi allow_login=false.
 * 4. Fail-safe: nếu Flagsmith không đạt được → KHÔNG chặn,
 *    app tiếp tục hoạt động bình thường. MaintenanceFilter không bao giờ trả 500.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MaintenanceFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final String LOGIN_PATH = "/api/v1/auth/login";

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

    private final FlagsmithService flagsmithService;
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

        // Fail-safe: lỗi khi đọc toggle hoặc config → không chặn, log warning
        boolean maintenanceOn;
        MaintenanceConfig config;
        try {
            maintenanceOn = flagsmithService.isFeatureEnabled("maintenance_mode");
            config = maintenanceOn
                    ? flagsmithService.getValue("maintenance_mode", MaintenanceConfig.class)
                    : null;
        } catch (Exception e) {
            log.warn("MaintenanceFilter: unexpected error reading maintenance state, allowing request: {}",
                    e.getMessage());
            filterChain.doFilter(request, response);
            return;
        }

        // Toggle TẮT → cho qua hết
        if (!maintenanceOn) {
            filterChain.doFilter(request, response);
            return;
        }

        // Toggle BẬT — đọc allow_login từ config (config null khi Flagsmith lỗi: coi allow_login=false)
        boolean allowLogin = config != null && config.isAllowLogin();
        if (allowLogin && PATH_MATCHER.match(LOGIN_PATH, uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Chặn với 503 — message từ config hoặc mặc định nếu config null
        String configMessage = config != null ? config.getMessage() : null;
        writeMaintenance(request, response, configMessage);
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
