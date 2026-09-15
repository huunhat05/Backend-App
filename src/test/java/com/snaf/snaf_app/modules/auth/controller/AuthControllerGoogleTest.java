package com.snaf.snaf_app.modules.auth.controller;

import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.security.JwtAuthenticationFilter;
import com.snaf.snaf_app.shared.infrastructure.security.MaintenanceFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MockMvc slice test cho POST /api/v1/auth/google — chỉ test tầng controller
 * (binding/validation/error mapping qua GlobalExceptionHandler), AuthService bị mock.
 *
 * LƯU Ý QUAN TRỌNG: dùng @AutoConfigureMockMvc(addFilters = false) để tắt toàn bộ
 * filter chain Spring Security (JwtAuthenticationFilter, MaintenanceFilter...).
 * Các filter này cần Redis/Flagsmith thật (RedisSupported, FlagsmithService...) nên
 * không hợp để dựng trong @WebMvcTest — dựng đủ mock cho chúng chỉ để pass-through
 * sẽ là "hack config" đúng nghĩa mà không kiểm chứng thêm được gì về bảo mật.
 * Việc /api/v1/auth/google nằm trong SecurityConfig.PUBLIC_ENDPOINTS (dùng chung bởi
 * cả SecurityFilterChain lẫn JwtAuthenticationFilter.shouldNotFilter) được xác nhận
 * bằng đọc code, KHÔNG bằng test này. Test này chỉ chứng minh: request không có
 * Authorization header vẫn tới được controller, và response/error mapping đúng.
 *
 * JwtAuthenticationFilter/MaintenanceFilter vẫn được @WebMvcTest tự động dựng làm bean
 * (Filter bean luôn nằm trong slice web, bất kể addFilters) nhưng constructor của chúng
 * cần JwtService/TokenBlacklistService/FlagsmithService — những bean tầng Redis/HTTP
 * ngoài phạm vi slice test này → phải @MockitoBean 2 filter đó để context load được.
 * Không set up bên trong (không cần stub doFilter) vì addFilters=false khiến chúng
 * không được gọi trong request thật sự.
 */
@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerGoogleTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private MaintenanceFilter maintenanceFilter;

    @Test
    void loginWithGoogle_validToken_returns200WithTokens() throws Exception {
        when(authService.loginWithGoogle(any())).thenReturn(TokenResponse.builder()
                .accessToken("access-123")
                .refreshToken("refresh-456")
                .tokenType("Bearer")
                .expiresIn(300)
                .build());

        // Không set header Authorization — endpoint phải public và vẫn trả 200
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"valid-google-id-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.accessToken").value("access-123"))
                .andExpect(jsonPath("$.result.refreshToken").value("refresh-456"));
    }

    @Test
    void loginWithGoogle_blankIdToken_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    void loginWithGoogle_missingIdTokenField_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    void loginWithGoogle_invalidGoogleToken_returns401() throws Exception {
        when(authService.loginWithGoogle(any())).thenThrow(new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID));

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"forged-token\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("google_token_invalid"));
    }
}
