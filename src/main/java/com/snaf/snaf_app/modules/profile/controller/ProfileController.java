package com.snaf.snaf_app.modules.profile.controller;

import com.snaf.snaf_app.modules.profile.dto.request.UpdateProfileRequest;
import com.snaf.snaf_app.modules.profile.dto.request.UpdateWeightRequest;
import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.dto.response.WeightLogResponse;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * B1 — hồ sơ sức khỏe + nhật ký cân nặng. Mọi endpoint yêu cầu đăng nhập (không có trong
 * SecurityConfig.PUBLIC_ENDPOINTS → mặc định anyRequest().authenticated()).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    @GetMapping("/profile")
    public ResponseEntity<ApiResponse<ProfileResponse>> getProfile(@AuthenticationPrincipal UUID accountId) {
        ProfileResponse result = profileService.getProfile(accountId);

        return ResponseEntity.ok(ApiResponse.<ProfileResponse>builder()
                .message("Lấy hồ sơ sức khỏe thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @PutMapping("/profile")
    public ResponseEntity<ApiResponse<ProfileResponse>> updateProfile(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody UpdateProfileRequest request) {
        ProfileResponse result = profileService.updateProfile(accountId, request);

        return ResponseEntity.ok(ApiResponse.<ProfileResponse>builder()
                .message("Cập nhật hồ sơ sức khỏe thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    /**
     * `date` nhận String thô (không phải @PathVariable LocalDate) — parse/validate thủ công
     * trong service qua DateUtils để trả đúng mã lỗi invalid_date thay vì để Spring tự convert
     * ném MethodArgumentTypeMismatchException (xem javadoc DateUtils).
     */
    @PutMapping("/weights/{date}")
    public ResponseEntity<ApiResponse<WeightLogResponse>> updateWeight(
            @AuthenticationPrincipal UUID accountId,
            @PathVariable String date,
            @Valid @RequestBody UpdateWeightRequest request) {
        WeightLogResponse result = profileService.updateWeight(accountId, date, request);

        return ResponseEntity.ok(ApiResponse.<WeightLogResponse>builder()
                .message("Cập nhật cân nặng thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
