package com.snaf.snaf_app.modules.auth.controller;

import com.snaf.snaf_app.modules.auth.dto.request.ChangePasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ForgotPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.GoogleLoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.LoginRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RefreshTokenRequest;
import com.snaf.snaf_app.modules.auth.dto.request.RegisterRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ResendOtpRequest;
import com.snaf.snaf_app.modules.auth.dto.request.ResetPasswordRequest;
import com.snaf.snaf_app.modules.auth.dto.request.VerifyOtpRequest;
import com.snaf.snaf_app.modules.auth.dto.response.TokenResponse;
import com.snaf.snaf_app.modules.auth.dto.response.UserResponse;
import com.snaf.snaf_app.modules.auth.services.AuthService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<Void>> register(@Valid @RequestBody RegisterRequest request) {
        authService.register(request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Đăng ký thành công. Vui lòng kiểm tra email để lấy mã OTP xác thực.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<ApiResponse<Void>> verifyOtp(@Valid @RequestBody VerifyOtpRequest request) {
        authService.verifyRegisterOtp(request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Xác thực email thành công. Bạn có thể đăng nhập ngay bây giờ.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<ApiResponse<Void>> resendOtp(@Valid @RequestBody ResendOtpRequest request) {
        authService.resendRegisterOtp(request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Đã gửi lại mã OTP. Vui lòng kiểm tra email.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Nếu email tồn tại trong hệ thống, mã OTP đặt lại mật khẩu đã được gửi. Vui lòng kiểm tra email.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Đặt lại mật khẩu thành công. Bạn có thể đăng nhập bằng mật khẩu mới.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(accountId, request);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Đổi mật khẩu thành công. Vui lòng đăng nhập lại.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<TokenResponse>> login(@Valid @RequestBody LoginRequest request) {
        TokenResponse tokens = authService.login(request);

        ApiResponse<TokenResponse> response = ApiResponse.<TokenResponse>builder()
                .message("Đăng nhập thành công.")
                .result(tokens)
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/google")
    public ResponseEntity<ApiResponse<TokenResponse>> loginWithGoogle(@Valid @RequestBody GoogleLoginRequest request) {
        TokenResponse tokens = authService.loginWithGoogle(request);

        ApiResponse<TokenResponse> response = ApiResponse.<TokenResponse>builder()
                .message("Đăng nhập thành công.")
                .result(tokens)
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        TokenResponse tokens = authService.refresh(request);

        ApiResponse<TokenResponse> response = ApiResponse.<TokenResponse>builder()
                .message("Làm mới token thành công.")
                .result(tokens)
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @Valid @RequestBody RefreshTokenRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader) {
        authService.logout(request, authorizationHeader);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .message("Đăng xuất thành công.")
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserResponse>> me(@AuthenticationPrincipal UUID accountId) {
        UserResponse user = authService.getCurrentUser(accountId);

        ApiResponse<UserResponse> response = ApiResponse.<UserResponse>builder()
                .message("Lấy thông tin tài khoản thành công.")
                .result(user)
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(response);
    }
}
