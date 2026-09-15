package com.snaf.snaf_app.modules.auth.controller;

import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.security.JwtAuthenticationFilter;
import com.snaf.snaf_app.shared.infrastructure.security.MaintenanceFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MockMvc slice test cho AuthController — DTO validation qua GlobalExceptionHandler, error-code
 * mapping, và cross-cutting VALID-01..04 (malformed JSON, unknown route, wrong HTTP method).
 * AuthService bị mock (tầng service đã test riêng trong AuthServiceImpl*Test).
 *
 * Cùng pattern @AutoConfigureMockMvc(addFilters = false) + @MockitoBean 2 filter như
 * AuthControllerGoogleTest — xem javadoc ở đó để biết lý do.
 */
@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private MaintenanceFilter maintenanceFilter;

    // ── REG-06/07/12/13: register validation ──────────────────────────

    @Test
    @DisplayName("REG-06: register with an invalid email format returns 400 validation_error on field email")
    void register_invalidEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"password123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.email").exists());
    }

    @Test
    @DisplayName("REG-07: register with a 7-character password returns 400 validation_error")
    void register_tooShortPassword_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"short12\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.password").exists());
    }

    @Test
    @DisplayName("REG-08: register with a complexity-compliant password (upper+lower+digit) is accepted (201)")
    void register_strongPassword_isAccepted() throws Exception {
        // Updated per B6 fix: RegisterRequest.password now requires the same upper+lower+digit
        // complexity as ResetPasswordRequest.newPassword (previously "aaaaaaaa" was accepted here
        // — see B6/register_weakAllLowercasePassword_shouldBeRejected below for the negative case).
        doNothing().when(authService).register(any());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"Password123\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("B6: register password policy now matches reset-password's complexity requirement")
    void register_weakAllLowercasePassword_shouldBeRejected() throws Exception {
        // BUG B6 (audit Finding #6, matrix REG-08/RESET-09) — FIXED: RegisterRequest.password used
        // to only have @Size(min=8,max=64), while ResetPasswordRequest.newPassword additionally
        // required upper+lower+digit via @Pattern, so a user could register with "aaaaaaaa" but
        // could not set that same value via reset-password. RegisterRequest.password now has the
        // same @Pattern, so this all-lowercase password is correctly rejected as 400. No longer
        // tagged known-bug — this is the current, correct behavior.
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"aaaaaaaa\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("REG-12: register with dob in the future returns 400 validation_error")
    void register_futureDob_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"password123\",\"dob\":\"2999-01-01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("REG-13: register with lowercase gender value returns 400 validation_error (case-sensitive pattern)")
    void register_lowercaseGender_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"password123\",\"gender\":\"male\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("register(): service ACCOUNT_EXISTS is mapped to HTTP 409 with code account_exists")
    void register_accountExists_returns409() throws Exception {
        doThrow(new ApiException(ErrorCode.ACCOUNT_EXISTS)).when(authService).register(any());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"Password123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("account_exists"));
    }

    // ── OTP-09: verify-otp validation ──────────────────────────────────

    @Test
    @DisplayName("OTP-09: verify-otp with a non-digit code returns 400 validation_error")
    void verifyOtp_nonDigitCode_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"otp\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("OTP-09: verify-otp with an 11-digit code returns 400 validation_error")
    void verifyOtp_tooLongCode_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"otp\":\"12345678901\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("verify-otp(): service ACCOUNT_NOT_FOUND is mapped to HTTP 404")
    void verifyOtp_accountNotFound_returns404() throws Exception {
        doThrow(new ApiException(ErrorCode.ACCOUNT_NOT_FOUND)).when(authService).verifyRegisterOtp(any());

        mockMvc.perform(post("/api/v1/auth/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"otp\":\"123456\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("account_not_found"));
    }

    // ── RESEND-08 ────────────────────────────────────────────────────

    @Test
    @DisplayName("RESEND-08: resend-otp with an invalid email format returns 400 validation_error")
    void resendOtp_invalidEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    // ── FORGOT-06 ────────────────────────────────────────────────────

    @Test
    @DisplayName("FORGOT-06: forgot-password with a blank email returns 400 validation_error")
    void forgotPassword_blankEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("forgot-password(): always returns 200 with a generic message regardless of service outcome")
    void forgotPassword_alwaysReturns200() throws Exception {
        doNothing().when(authService).forgotPassword(any());

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk());
    }

    // ── RESET-09 ─────────────────────────────────────────────────────

    @Test
    @DisplayName("RESET-09: reset-password with a no-uppercase password returns 400 validation_error")
    void resetPassword_weakPasswordNoUppercase_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"otp\":\"123456\",\"newPassword\":\"password1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("reset-password(): service ACCOUNT_LOCKED is mapped to HTTP 403")
    void resetPassword_accountLocked_returns403() throws Exception {
        doThrow(new ApiException(ErrorCode.ACCOUNT_LOCKED)).when(authService).resetPassword(any());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"otp\":\"123456\",\"newPassword\":\"Password1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("account_locked"));
    }

    // ── LOGIN-10 ─────────────────────────────────────────────────────

    @Test
    @DisplayName("LOGIN-10: login with a blank email and password returns 400 validation_error for both fields")
    void login_blankEmailAndPassword_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.email").exists())
                .andExpect(jsonPath("$.result.password").exists());
    }

    @Test
    @DisplayName("login(): service INVALID_CREDENTIALS is mapped to HTTP 401")
    void login_invalidCredentials_returns401() throws Exception {
        when(authService.login(any())).thenThrow(new ApiException(ErrorCode.INVALID_CREDENTIALS));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_credentials"));
    }

    @Test
    @DisplayName("login(): 200 with tokens on success")
    void login_success_returns200WithTokens() throws Exception {
        when(authService.login(any())).thenReturn(TokenResponse.builder()
                .accessToken("access-1").refreshToken("refresh-1").expiresIn(300).build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"Password1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.accessToken").value("access-1"));
    }

    // ── REFRESH-09 / LOGOUT-07 ───────────────────────────────────────

    @Test
    @DisplayName("REFRESH-09: refresh with a blank refreshToken returns 400 validation_error")
    void refresh_blankToken_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("LOGOUT-07: logout with a blank refreshToken returns 400 validation_error")
    void logout_blankToken_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    @DisplayName("logout(): 200 even without an Authorization header")
    void logout_noAuthorizationHeader_returns200() throws Exception {
        doNothing().when(authService).logout(any(), any());

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"some-token\"}"))
                .andExpect(status().isOk());
    }

    // ── VALID-01: malformed JSON ─────────────────────────────────────

    @Test
    @DisplayName("VALID-01: malformed JSON body returns 400 invalid_format")
    void register_malformedJson_returns400InvalidFormat() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-valid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_format"));
    }

    // ── VALID-02: unknown route ───────────────────────────────────────

    @Test
    @DisplayName("VALID-02: unknown route under /api/v1/auth/** returns 404 api_not_found")
    void unknownRoute_returns404ApiNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/auth/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("api_not_found"));
    }

    // ── VALID-03 / B11: wrong HTTP method ────────────────────────────

    @Test
    @DisplayName("B11/VALID-03: wrong HTTP method on /login returns 405, not 500")
    void wrongHttpMethod_onLogin_shouldReturn405NotInternalServerError_B11() throws Exception {
        // BUG B11 (matrix VALID-03) — FIXED: GlobalExceptionHandler now has an @ExceptionHandler
        // for HttpRequestMethodNotSupportedException mapping to ErrorCode.METHOD_NOT_ALLOWED (405)
        // instead of falling through to the generic Exception handler as 500. No longer known-bug.
        mockMvc.perform(get("/api/v1/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("method_not_allowed"));
    }
}
