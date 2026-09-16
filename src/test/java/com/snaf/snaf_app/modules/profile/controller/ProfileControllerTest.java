package com.snaf.snaf_app.modules.profile.controller;

import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.dto.response.WeightLogResponse;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.security.JwtAuthenticationFilter;
import com.snaf.snaf_app.shared.infrastructure.security.MaintenanceFilter;
import com.snaf.snaf_app.shared.infrastructure.security.RestAccessDeniedHandler;
import com.snaf.snaf_app.shared.infrastructure.security.RestAuthenticationEntryPoint;
import com.snaf.snaf_app.shared.infrastructure.security.SecurityConfig;
import com.snaf.snaf_app.shared.infrastructure.security.SecurityErrorResponseWriter;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MockMvc slice test cho ProfileController — envelope ApiResponse (code/message/result/timestamp),
 * DTO validation (UpdateProfileRequest/UpdateWeightRequest), error-code mapping và security.
 * ProfileService bị mock (tầng service đã test riêng trong ProfileServiceImplTest).
 *
 * Khác với AuthControllerTest (dùng @AutoConfigureMockMvc(addFilters=false) vì các endpoint
 * auth là public), MỌI endpoint /profile đều yêu cầu đăng nhập (@AuthenticationPrincipal UUID,
 * xem SecurityConfig.PUBLIC_ENDPOINTS không liệt kê /profile hay /weights/**) nên test này GIỮ
 * filter chain thật (không addFilters=false) bằng cách @Import(SecurityConfig.class) + các bean
 * xử lý lỗi 401/403 thật (RestAuthenticationEntryPoint/RestAccessDeniedHandler/
 * SecurityErrorResponseWriter) — để test "chưa đăng nhập -> 401" đúng với hành vi production.
 * JwtAuthenticationFilter/MaintenanceFilter (cần bean JwtService/FlagsmithService... không có
 * trong slice test) bị mock thành pass-through (chỉ gọi tiếp filter chain, không set
 * Authentication) — accountId cho các test "đã đăng nhập" được set thủ công qua authAs(...)
 * (SecurityMockMvcRequestPostProcessors.authentication), tương đương JwtAuthenticationFilter
 * thật set principal = UUID accountId (xem JwtAuthenticationFilter).
 */
@WebMvcTest(controllers = ProfileController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
        SecurityErrorResponseWriter.class})
class ProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProfileService profileService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private MaintenanceFilter maintenanceFilter;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @BeforeEach
    void passThroughSecurityFilters() throws Exception {
        doAnswer(inv -> {
            FilterChain chain = inv.getArgument(2);
            chain.doFilter(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
        doAnswer(inv -> {
            FilterChain chain = inv.getArgument(2);
            chain.doFilter(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(maintenanceFilter).doFilter(any(), any(), any());
    }

    /** Giả lập request đã đăng nhập với principal = accountId (giống JwtAuthenticationFilter thật). */
    private static RequestPostProcessor authAs(UUID accountId) {
        return SecurityMockMvcRequestPostProcessors.authentication(
                new UsernamePasswordAuthenticationToken(accountId, null, List.of()));
    }

    private ProfileResponse sampleProfileResponse() {
        return ProfileResponse.builder()
                .fullName("Nguyen Van A")
                .email("user@example.com")
                .dob(LocalDate.of(2000, 5, 20))
                .age(25)
                .gender(Gender.MALE)
                .heightCm(175.0)
                .weightKg(70.0)
                .activityLevel(ActivityLevel.MODERATE)
                .goal(Goal.LOSE)
                .targetWeightKg(65.0)
                .completed(true)
                .targets(TargetsResponse.builder().calories(2030).proteinG(118).fatG(56).carbsG(263).build())
                .build();
    }

    private String validUpdateProfileBody() {
        return """
                {
                  "fullName": "Nguyen Van A",
                  "dob": "2000-05-20",
                  "gender": "MALE",
                  "heightCm": 175,
                  "weightKg": 70.5,
                  "activityLevel": "MODERATE",
                  "goal": "LOSE",
                  "targetWeightKg": 65
                }
                """;
    }

    // ── GET /profile ────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /profile")
    class GetProfile {

        @Test
        @DisplayName("đã đăng nhập -> 200, envelope success với đầy đủ field ProfileResponse")
        void authenticated_returns200WithProfileEnvelope() throws Exception {
            when(profileService.getProfile(ACCOUNT_ID)).thenReturn(sampleProfileResponse());

            mockMvc.perform(get("/api/v1/profile").with(authAs(ACCOUNT_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("success"))
                    .andExpect(jsonPath("$.result.email").value("user@example.com"))
                    .andExpect(jsonPath("$.result.completed").value(true))
                    .andExpect(jsonPath("$.result.targets.calories").value(2030))
                    .andExpect(jsonPath("$.timestamp").exists());
        }

        @Test
        @DisplayName("chưa có health_profiles -> vẫn 200, completed=false, targets=null")
        void incompleteProfile_stillReturns200() throws Exception {
            ProfileResponse incomplete = ProfileResponse.builder()
                    .email("user@example.com").completed(false).targets(null).build();
            when(profileService.getProfile(ACCOUNT_ID)).thenReturn(incomplete);

            mockMvc.perform(get("/api/v1/profile").with(authAs(ACCOUNT_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.result.completed").value(false))
                    .andExpect(jsonPath("$.result.targets").value(org.hamcrest.Matchers.nullValue()));
        }

        @Test
        @DisplayName("chưa đăng nhập (không có Authentication) -> 401 unauthenticated")
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/profile"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("unauthenticated"));
        }

        @Test
        @DisplayName("service ném ACCOUNT_NOT_FOUND -> 404 account_not_found")
        void accountNotFound_returns404() throws Exception {
            when(profileService.getProfile(ACCOUNT_ID)).thenThrow(new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

            mockMvc.perform(get("/api/v1/profile").with(authAs(ACCOUNT_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("account_not_found"));
        }
    }

    // ── PUT /profile ────────────────────────────────────────────────

    @Nested
    @DisplayName("PUT /profile")
    class UpdateProfile {

        @Test
        @DisplayName("body hợp lệ, đã đăng nhập -> 200, envelope success với ProfileResponse cập nhật")
        void validBody_returns200WithUpdatedProfile() throws Exception {
            when(profileService.updateProfile(eq(ACCOUNT_ID), any())).thenReturn(sampleProfileResponse());

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validUpdateProfileBody()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("success"))
                    .andExpect(jsonPath("$.result.completed").value(true));
        }

        @Test
        @DisplayName("thiếu toàn bộ field required (dob/gender/heightCm/weightKg/activityLevel/goal) -> 400 validation_error")
        void missingAllRequiredFields_returns400ValidationError() throws Exception {
            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.dob").exists())
                    .andExpect(jsonPath("$.result.gender").exists())
                    .andExpect(jsonPath("$.result.heightCm").exists())
                    .andExpect(jsonPath("$.result.weightKg").exists())
                    .andExpect(jsonPath("$.result.activityLevel").exists())
                    .andExpect(jsonPath("$.result.goal").exists());
        }

        @Test
        @DisplayName("tuổi < 13 (dob quá gần hiện tại) -> 400 validation_error")
        void ageBelowMinimum_returns400ValidationError() throws Exception {
            String tooYoungDob = LocalDate.now().minusYears(5).toString();
            String body = """
                    {
                      "dob": "%s",
                      "gender": "MALE",
                      "heightCm": 150,
                      "weightKg": 45,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """.formatted(tooYoungDob);

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"));
        }

        @Test
        @DisplayName("tuổi > 100 (dob quá xa quá khứ) -> 400 validation_error")
        void ageAboveMaximum_returns400ValidationError() throws Exception {
            String tooOldDob = LocalDate.now().minusYears(110).toString();
            String body = """
                    {
                      "dob": "%s",
                      "gender": "MALE",
                      "heightCm": 170,
                      "weightKg": 65,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """.formatted(tooOldDob);

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"));
        }

        @Test
        @DisplayName("heightCm ngoài phạm vi 100..250 (vd 50) -> 400 validation_error")
        void heightOutOfRange_returns400ValidationError() throws Exception {
            String body = """
                    {
                      "dob": "2000-05-20",
                      "gender": "MALE",
                      "heightCm": 50,
                      "weightKg": 65,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """;

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.heightCm").exists());
        }

        @Test
        @DisplayName("weightKg ngoài phạm vi 30..300 (vd 500) -> 400 validation_error")
        void weightOutOfRange_returns400ValidationError() throws Exception {
            String body = """
                    {
                      "dob": "2000-05-20",
                      "gender": "MALE",
                      "heightCm": 170,
                      "weightKg": 500,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """;

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.weightKg").exists());
        }

        @Test
        @DisplayName("targetWeightKg ngoài phạm vi 30..300 -> 400 validation_error")
        void targetWeightOutOfRange_returns400ValidationError() throws Exception {
            String body = """
                    {
                      "dob": "2000-05-20",
                      "gender": "MALE",
                      "heightCm": 170,
                      "weightKg": 65,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN",
                      "targetWeightKg": 10
                    }
                    """;

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.targetWeightKg").exists());
        }

        @Test
        @DisplayName("fullName vượt quá 100 ký tự -> 400 validation_error")
        void fullNameTooLong_returns400ValidationError() throws Exception {
            String longName = "A".repeat(101);
            String body = """
                    {
                      "fullName": "%s",
                      "dob": "2000-05-20",
                      "gender": "MALE",
                      "heightCm": 170,
                      "weightKg": 65,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """.formatted(longName);

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.fullName").exists());
        }

        @Test
        @DisplayName("gender sai enum (chữ thường) -> 400 validation_error (JSON enum case-sensitive)")
        void lowercaseGenderEnum_returns400ValidationError() throws Exception {
            String body = """
                    {
                      "dob": "2000-05-20",
                      "gender": "male",
                      "heightCm": 170,
                      "weightKg": 65,
                      "activityLevel": "MODERATE",
                      "goal": "MAINTAIN"
                    }
                    """;

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("malformed JSON -> 400 invalid_format")
        void malformedJson_returns400InvalidFormat() throws Exception {
            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{not-valid-json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid_format"));
        }

        @Test
        @DisplayName("chưa đăng nhập -> 401 unauthenticated (không tới được validation/service)")
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(put("/api/v1/profile")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validUpdateProfileBody()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("unauthenticated"));
        }

        @Test
        @DisplayName("service ném ACCOUNT_NOT_FOUND -> 404 account_not_found")
        void serviceAccountNotFound_returns404() throws Exception {
            when(profileService.updateProfile(eq(ACCOUNT_ID), any()))
                    .thenThrow(new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

            mockMvc.perform(put("/api/v1/profile")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validUpdateProfileBody()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("account_not_found"));
        }
    }

    // ── PUT /weights/{date} ─────────────────────────────────────────

    @Nested
    @DisplayName("PUT /weights/{date}")
    class UpdateWeight {

        @Test
        @DisplayName("body hợp lệ, đã đăng nhập -> 200, envelope success với WeightLogResponse")
        void validBody_returns200WithWeightLog() throws Exception {
            when(profileService.updateWeight(eq(ACCOUNT_ID), eq("2026-09-15"), any()))
                    .thenReturn(WeightLogResponse.builder()
                            .date(LocalDate.of(2026, 9, 15)).weightKg(64.8).build());

            mockMvc.perform(put("/api/v1/weights/2026-09-15")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"weightKg\": 64.8}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("success"))
                    .andExpect(jsonPath("$.result.date").value("2026-09-15"))
                    .andExpect(jsonPath("$.result.weightKg").value(64.8));
        }

        @Test
        @DisplayName("weightKg null -> 400 validation_error")
        void weightKgNull_returns400ValidationError() throws Exception {
            mockMvc.perform(put("/api/v1/weights/2026-09-15")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.weightKg").exists());
        }

        @Test
        @DisplayName("weightKg ngoài phạm vi 30..300 (vd 5) -> 400 validation_error")
        void weightKgOutOfRange_returns400ValidationError() throws Exception {
            mockMvc.perform(put("/api/v1/weights/2026-09-15")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"weightKg\": 5}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation_error"))
                    .andExpect(jsonPath("$.result.weightKg").exists());
        }

        @Test
        @DisplayName("date path sai định dạng -> service ném INVALID_DATE -> 400 invalid_date")
        void badDatePath_returns400InvalidDate() throws Exception {
            // `date` là @PathVariable String (không phải LocalDate) -> Spring KHÔNG tự convert/ném
            // MethodArgumentTypeMismatchException ở đây; validate ngày xảy ra thủ công trong service
            // qua DateUtils.parseAndValidate (xem javadoc DateUtils/ProfileController) -> ApiException
            // INVALID_DATE bị GlobalExceptionHandler bắt thành 400 invalid_date, KHÔNG phải 500.
            when(profileService.updateWeight(eq(ACCOUNT_ID), eq("not-a-date"), any()))
                    .thenThrow(new ApiException(ErrorCode.INVALID_DATE));

            mockMvc.perform(put("/api/v1/weights/not-a-date")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"weightKg\": 64.8}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid_date"));
        }

        @Test
        @DisplayName("date path ngoài phạm vi (trước 2020-01-01) -> service ném INVALID_DATE -> 400")
        void dateOutOfRange_returns400InvalidDate() throws Exception {
            when(profileService.updateWeight(eq(ACCOUNT_ID), eq("2019-01-01"), any()))
                    .thenThrow(new ApiException(ErrorCode.INVALID_DATE));

            mockMvc.perform(put("/api/v1/weights/2019-01-01")
                            .with(authAs(ACCOUNT_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"weightKg\": 64.8}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid_date"));
        }

        @Test
        @DisplayName("chưa đăng nhập -> 401 unauthenticated")
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(put("/api/v1/weights/2026-09-15")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"weightKg\": 64.8}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("unauthenticated"));
        }
    }
}
