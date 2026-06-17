package com.snaf.snaf_app.shared.infrastructure.security;

import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Chặn request chưa đăng nhập (không có token) vào endpoint cần xác thực.
 * Mặc định Spring Security trả lỗi rỗng, custom lại để trả JSON đúng format ApiResponse.
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorResponseWriter errorWriter;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        errorWriter.write(request, response, ErrorCode.UNAUTHENTICATED);
    }
}
