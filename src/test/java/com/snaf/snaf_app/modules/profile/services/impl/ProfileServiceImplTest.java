package com.snaf.snaf_app.modules.profile.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.profile.dto.request.UpdateProfileRequest;
import com.snaf.snaf_app.modules.profile.dto.request.UpdateWeightRequest;
import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.dto.response.WeightLogResponse;
import com.snaf.snaf_app.modules.profile.entity.HealthProfile;
import com.snaf.snaf_app.modules.profile.entity.WeightLog;
import com.snaf.snaf_app.modules.profile.repository.HealthProfileRepository;
import com.snaf.snaf_app.modules.profile.repository.WeightLogRepository;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.nutrition.NutritionTargetCalculator;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test cho ProfileServiceImpl — B1 hồ sơ sức khỏe + nhật ký cân nặng (xem contract).
 * Repository/calculator đều bị mock (Mockito) — test hành vi thực tế của impl, không phải
 * hành vi lý tưởng theo contract (mọi sai khác được ghi lại trong báo cáo cuối cùng).
 */
@ExtendWith(MockitoExtension.class)
class ProfileServiceImplTest {

    @Mock private AccountRepository accountRepository;
    @Mock private HealthProfileRepository healthProfileRepository;
    @Mock private WeightLogRepository weightLogRepository;
    @Mock private NutritionTargetCalculator targetCalculator;

    @InjectMocks
    private ProfileServiceImpl profileService;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    private Account accountWithoutHealthInfo() {
        return Account.builder().id(ACCOUNT_ID).email("user@example.com").build();
    }

    private Account completeAccount() {
        return Account.builder().id(ACCOUNT_ID).email("user@example.com")
                .fullName("Nguyen Van A").dob(LocalDate.of(2000, 5, 20)).gender("MALE").build();
    }

    private HealthProfile completeHealthProfile() {
        return HealthProfile.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID)
                .heightCm(175.0).weightKg(70.0).activityLevel(ActivityLevel.MODERATE)
                .goal(Goal.LOSE).targetWeightKg(65.0).build();
    }

    private UpdateProfileRequest.UpdateProfileRequestBuilder validUpdateRequestBuilder() {
        return UpdateProfileRequest.builder()
                .dob(LocalDate.of(2000, 5, 20))
                .gender(Gender.MALE)
                .heightCm(175.0)
                .weightKg(70.0)
                .activityLevel(ActivityLevel.MODERATE)
                .goal(Goal.LOSE)
                .targetWeightKg(65.0);
    }

    // ── getProfile ──────────────────────────────────────────────────

    @Nested
    @DisplayName("getProfile()")
    class GetProfile {

        @Test
        @DisplayName("account không tồn tại -> ApiException ACCOUNT_NOT_FOUND")
        void accountNotFound_throwsAccountNotFound() {
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> profileService.getProfile(ACCOUNT_ID))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

            verifyNoInteractions(healthProfileRepository);
        }

        @Test
        @DisplayName("chưa có dòng health_profiles -> completed=false, targets=null, field sức khỏe null")
        void noHealthProfileRow_returnsIncompleteProfile() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

            ProfileResponse result = profileService.getProfile(ACCOUNT_ID);

            assertThat(result.isCompleted()).isFalse();
            assertThat(result.getTargets()).isNull();
            assertThat(result.getHeightCm()).isNull();
            assertThat(result.getWeightKg()).isNull();
            assertThat(result.getActivityLevel()).isNull();
            assertThat(result.getGoal()).isNull();
            assertThat(result.getTargetWeightKg()).isNull();
            assertThat(result.getAge()).isNull();
            assertThat(result.getGender()).isNull();
            assertThat(result.getEmail()).isEqualTo("user@example.com");
            verifyNoInteractions(targetCalculator);
        }

        @Test
        @DisplayName("hồ sơ đầy đủ (dob/gender/height/weight/activity/goal đều có) -> completed=true, targets được tính")
        void completeProfile_returnsCompletedWithComputedTargets() {
            Account account = completeAccount();
            HealthProfile healthProfile = completeHealthProfile();
            TargetsResponse targets = TargetsResponse.builder()
                    .calories(2000).proteinG(120).fatG(60).carbsG(200).build();

            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(healthProfile));
            when(targetCalculator.calculateAge(account.getDob())).thenReturn(25);
            when(targetCalculator.calculate(account.getDob(), Gender.MALE, 175.0, 70.0,
                    ActivityLevel.MODERATE, Goal.LOSE)).thenReturn(targets);

            ProfileResponse result = profileService.getProfile(ACCOUNT_ID);

            assertThat(result.isCompleted()).isTrue();
            assertThat(result.getTargets()).isSameAs(targets);
            assertThat(result.getAge()).isEqualTo(25);
            assertThat(result.getGender()).isEqualTo(Gender.MALE);
            assertThat(result.getHeightCm()).isEqualTo(175.0);
            assertThat(result.getWeightKg()).isEqualTo(70.0);
            assertThat(result.getActivityLevel()).isEqualTo(ActivityLevel.MODERATE);
            assertThat(result.getGoal()).isEqualTo(Goal.LOSE);
            assertThat(result.getTargetWeightKg()).isEqualTo(65.0);
        }

        @Test
        @DisplayName("có health_profile nhưng thiếu 1 field bắt buộc (goal null) -> completed=false, targets=null")
        void healthProfileMissingOneRequiredField_isNotCompleted() {
            Account account = completeAccount();
            HealthProfile healthProfile = completeHealthProfile();
            healthProfile.setGoal(null);

            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(healthProfile));
            when(targetCalculator.calculateAge(account.getDob())).thenReturn(25);

            ProfileResponse result = profileService.getProfile(ACCOUNT_ID);

            assertThat(result.isCompleted()).isFalse();
            assertThat(result.getTargets()).isNull();
        }

        @Test
        @DisplayName("dob null -> age null (không gọi targetCalculator.calculateAge)")
        void dobNull_ageIsNullAndCalculatorNotCalledForAge() {
            Account account = accountWithoutHealthInfo();
            account.setGender("FEMALE");
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

            ProfileResponse result = profileService.getProfile(ACCOUNT_ID);

            assertThat(result.getAge()).isNull();
            assertThat(result.getGender()).isEqualTo(Gender.FEMALE);
            verify(targetCalculator, never()).calculateAge(any());
        }
    }

    // ── updateProfile ───────────────────────────────────────────────

    @Nested
    @DisplayName("updateProfile()")
    class UpdateProfile {

        @Test
        @DisplayName("account không tồn tại -> ApiException ACCOUNT_NOT_FOUND")
        void accountNotFound_throwsAccountNotFound() {
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
            UpdateProfileRequest request = validUpdateRequestBuilder().build();

            assertThatThrownBy(() -> profileService.updateProfile(ACCOUNT_ID, request))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND);

            verifyNoInteractions(healthProfileRepository);
            verifyNoInteractions(weightLogRepository);
        }

        @Test
        @DisplayName("chưa có health_profiles -> tạo mới (getOrCreateHealthProfile -> saveAndFlush)")
        void noExistingHealthProfile_createsNewOne() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
            HealthProfile created = HealthProfile.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID).build();
            when(healthProfileRepository.saveAndFlush(any(HealthProfile.class))).thenReturn(created);
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().build();
            ProfileResponse result = profileService.updateProfile(ACCOUNT_ID, request);

            verify(healthProfileRepository).saveAndFlush(any(HealthProfile.class));
            verify(healthProfileRepository).save(created);
            assertThat(created.getHeightCm()).isEqualTo(175.0);
            assertThat(created.getWeightKg()).isEqualTo(70.0);
            assertThat(created.getActivityLevel()).isEqualTo(ActivityLevel.MODERATE);
            assertThat(created.getGoal()).isEqualTo(Goal.LOSE);
            assertThat(created.getTargetWeightKg()).isEqualTo(65.0);
            assertThat(result.isCompleted()).isTrue();
        }

        @Test
        @DisplayName("đã có health_profiles -> cập nhật dòng hiện có, không tạo mới")
        void existingHealthProfile_updatesInPlace() {
            Account account = accountWithoutHealthInfo();
            HealthProfile existing = HealthProfile.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID)
                    .heightCm(160.0).weightKg(55.0).activityLevel(ActivityLevel.SEDENTARY).goal(Goal.GAIN).build();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().build();
            profileService.updateProfile(ACCOUNT_ID, request);

            verify(healthProfileRepository, never()).saveAndFlush(any());
            verify(healthProfileRepository).save(existing);
            assertThat(existing.getHeightCm()).isEqualTo(175.0);
            assertThat(existing.getActivityLevel()).isEqualTo(ActivityLevel.MODERATE);
            assertThat(existing.getGoal()).isEqualTo(Goal.LOSE);
        }

        @Test
        @DisplayName("fullName toàn khoảng trắng -> lưu thành null (không phải chuỗi rỗng)")
        void fullNameWhitespaceOnly_isStoredAsNull() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().fullName("   ").build();
            profileService.updateProfile(ACCOUNT_ID, request);

            assertThat(account.getFullName()).isNull();
        }

        @Test
        @DisplayName("fullName có nội dung + khoảng trắng bao quanh -> được trim trước khi lưu")
        void fullNameWithSurroundingWhitespace_isTrimmed() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().fullName("  Nguyen Van B  ").build();
            profileService.updateProfile(ACCOUNT_ID, request);

            assertThat(account.getFullName()).isEqualTo("Nguyen Van B");
        }

        @Test
        @DisplayName("fullName null trong request -> giữ nguyên fullName cũ của account (không set null)")
        void fullNameNullInRequest_keepsExistingAccountFullName() {
            Account account = accountWithoutHealthInfo();
            account.setFullName("Ten Cu");
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().fullName(null).build();
            profileService.updateProfile(ACCOUNT_ID, request);

            assertThat(account.getFullName()).isEqualTo("Ten Cu");
        }

        @Test
        @DisplayName("upsert weight_logs 'hôm nay': chưa có log hôm nay -> tạo mới qua saveAndFlush")
        void noWeightLogToday_createsNewWeightLog() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().weightKg(72.5).build();
            profileService.updateProfile(ACCOUNT_ID, request);

            ArgumentCaptor<WeightLog> captor = ArgumentCaptor.forClass(WeightLog.class);
            verify(weightLogRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getAccountId()).isEqualTo(ACCOUNT_ID);
            assertThat(captor.getValue().getLogDate()).isEqualTo(DateUtils.today());
            assertThat(captor.getValue().getWeightKg()).isEqualTo(72.5);
            verify(weightLogRepository, never()).save(any());
        }

        @Test
        @DisplayName("upsert weight_logs 'hôm nay': đã có log hôm nay -> cập nhật weightKg, không tạo mới")
        void existingWeightLogToday_updatesInPlace() {
            Account account = accountWithoutHealthInfo();
            WeightLog existingLog = WeightLog.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID)
                    .logDate(DateUtils.today()).weightKg(69.0).build();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.of(existingLog));
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            UpdateProfileRequest request = validUpdateRequestBuilder().weightKg(72.5).build();
            profileService.updateProfile(ACCOUNT_ID, request);

            verify(weightLogRepository, never()).saveAndFlush(any());
            verify(weightLogRepository).save(existingLog);
            assertThat(existingLog.getWeightKg()).isEqualTo(72.5);
        }

        @Test
        @DisplayName("gender được set vào account bằng Gender.name() và dob được ghi đè")
        void genderAndDob_areWrittenToAccount() {
            Account account = accountWithoutHealthInfo();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));
            when(weightLogRepository.findByAccountIdAndLogDate(eq(ACCOUNT_ID), any())).thenReturn(Optional.empty());
            when(targetCalculator.calculateAge(any())).thenReturn(25);
            when(targetCalculator.calculate(any(), any(), anyDouble(), anyDouble(), any(), any()))
                    .thenReturn(TargetsResponse.builder().calories(2000).proteinG(120).fatG(60).carbsG(200).build());

            LocalDate newDob = LocalDate.of(1995, 3, 10);
            UpdateProfileRequest request = validUpdateRequestBuilder().dob(newDob).gender(Gender.FEMALE).build();
            profileService.updateProfile(ACCOUNT_ID, request);

            assertThat(account.getDob()).isEqualTo(newDob);
            assertThat(account.getGender()).isEqualTo("FEMALE");
        }
    }

    // ── updateWeight ────────────────────────────────────────────────

    @Nested
    @DisplayName("updateWeight()")
    class UpdateWeight {

        private final UpdateWeightRequest request = UpdateWeightRequest.builder().weightKg(64.8).build();

        @Test
        @DisplayName("date sai định dạng -> ApiException INVALID_DATE, không đụng tới repository nào")
        void invalidDateFormat_throwsInvalidDateWithoutTouchingRepositories() {
            assertThatThrownBy(() -> profileService.updateWeight(ACCOUNT_ID, "not-a-date", request))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);

            verifyNoInteractions(weightLogRepository);
            verifyNoInteractions(healthProfileRepository);
        }

        @Test
        @DisplayName("date đúng định dạng nhưng ngoài phạm vi (trước 2020-01-01) -> ApiException INVALID_DATE")
        void dateOutOfRange_throwsInvalidDate() {
            assertThatThrownBy(() -> profileService.updateWeight(ACCOUNT_ID, "2019-12-31", request))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);

            verifyNoInteractions(weightLogRepository);
        }

        @Test
        @DisplayName("ngày mới -> tạo weight_logs mới qua saveAndFlush")
        void newDate_createsWeightLog() {
            String rawDate = DateUtils.today().toString();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.empty());
            when(weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(ACCOUNT_ID)).thenReturn(Optional.empty());
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));

            WeightLogResponse result = profileService.updateWeight(ACCOUNT_ID, rawDate, request);

            ArgumentCaptor<WeightLog> captor = ArgumentCaptor.forClass(WeightLog.class);
            verify(weightLogRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getWeightKg()).isEqualTo(64.8);
            assertThat(result.getDate()).isEqualTo(DateUtils.today());
            assertThat(result.getWeightKg()).isEqualTo(64.8);
        }

        @Test
        @DisplayName("ngày đã có log -> cập nhật weight_logs hiện có, không tạo mới")
        void existingDate_updatesWeightLog() {
            String rawDate = DateUtils.today().toString();
            WeightLog existingLog = WeightLog.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID)
                    .logDate(DateUtils.today()).weightKg(60.0).build();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.of(existingLog));
            when(weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(ACCOUNT_ID)).thenReturn(Optional.of(existingLog));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(completeHealthProfile()));

            profileService.updateWeight(ACCOUNT_ID, rawDate, request);

            verify(weightLogRepository, never()).saveAndFlush(any());
            verify(weightLogRepository).save(existingLog);
            assertThat(existingLog.getWeightKg()).isEqualTo(64.8);
        }

        @Test
        @DisplayName("date >= ngày log mới nhất -> cập nhật luôn health_profiles.weight_kg (dòng đã tồn tại)")
        void dateIsLatestOrNewer_updatesHealthProfileWeight() {
            String rawDate = DateUtils.today().toString();
            HealthProfile healthProfile = completeHealthProfile();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.empty());
            // Không có log nào khác -> findFirstByAccountIdOrderByLogDateDesc trả rỗng
            // -> impl fallback latestLogDate = date đang set -> luôn coi là ">= latest"
            when(weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(ACCOUNT_ID)).thenReturn(Optional.empty());
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(healthProfile));

            profileService.updateWeight(ACCOUNT_ID, rawDate, request);

            verify(healthProfileRepository).save(healthProfile);
            assertThat(healthProfile.getWeightKg()).isEqualTo(64.8);
        }

        @Test
        @DisplayName("date < ngày log mới nhất (ghi bù ngày cũ) -> KHÔNG cập nhật health_profiles.weight_kg")
        void dateIsOlderThanLatest_doesNotUpdateHealthProfileWeight() {
            String rawDate = DateUtils.today().minusDays(5).toString();
            LocalDate backfillDate = DateUtils.today().minusDays(5);
            WeightLog latestLog = WeightLog.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID)
                    .logDate(DateUtils.today()).weightKg(70.0).build();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, backfillDate)).thenReturn(Optional.empty());
            when(weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(ACCOUNT_ID)).thenReturn(Optional.of(latestLog));

            profileService.updateWeight(ACCOUNT_ID, rawDate, request);

            verifyNoInteractions(healthProfileRepository);
        }

        @Test
        @DisplayName("date >= latest nhưng chưa có health_profiles -> tạo mới rồi set weightKg")
        void dateIsLatestAndNoExistingHealthProfile_createsHealthProfileWithWeight() {
            String rawDate = DateUtils.today().toString();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, DateUtils.today())).thenReturn(Optional.empty());
            when(weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(ACCOUNT_ID)).thenReturn(Optional.empty());
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());
            HealthProfile created = HealthProfile.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID).build();
            when(healthProfileRepository.saveAndFlush(any(HealthProfile.class))).thenReturn(created);

            profileService.updateWeight(ACCOUNT_ID, rawDate, request);

            verify(healthProfileRepository).saveAndFlush(any(HealthProfile.class));
            verify(healthProfileRepository).save(created);
            assertThat(created.getWeightKg()).isEqualTo(64.8);
            // các field sức khỏe khác vẫn null (không phải là body cập nhật đầy đủ hồ sơ)
            assertThat(created.getHeightCm()).isNull();
            assertThat(created.getActivityLevel()).isNull();
        }
    }

    // ── getCurrentTargets ───────────────────────────────────────────

    @Nested
    @DisplayName("getCurrentTargets()")
    class GetCurrentTargets {

        @Test
        @DisplayName("account không tồn tại -> trả về null (không ném exception)")
        void accountNotFound_returnsNull() {
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThat(profileService.getCurrentTargets(ACCOUNT_ID)).isNull();
            verifyNoInteractions(healthProfileRepository);
        }

        @Test
        @DisplayName("chưa có health_profiles -> trả về null (hồ sơ chưa hoàn thiện)")
        void noHealthProfile_returnsNull() {
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(completeAccount()));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThat(profileService.getCurrentTargets(ACCOUNT_ID)).isNull();
        }

        @Test
        @DisplayName("hồ sơ đầy đủ -> trả về TargetsResponse từ targetCalculator.calculate")
        void completeProfile_returnsComputedTargets() {
            Account account = completeAccount();
            HealthProfile healthProfile = completeHealthProfile();
            TargetsResponse targets = TargetsResponse.builder()
                    .calories(1800).proteinG(100).fatG(50).carbsG(180).build();
            when(accountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
            when(healthProfileRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(healthProfile));
            // Note: getCurrentTargets() only calls computeTargetsIfCompleted(), which never calls
            // targetCalculator.calculateAge() (that's only used by buildProfileResponse() for the
            // full ProfileResponse.age field) -- stubbing it here was unused and tripped Mockito's
            // UnnecessaryStubbingException under strict stubs.
            when(targetCalculator.calculate(account.getDob(), Gender.MALE, 175.0, 70.0,
                    ActivityLevel.MODERATE, Goal.LOSE)).thenReturn(targets);

            TargetsResponse result = profileService.getCurrentTargets(ACCOUNT_ID);

            assertThat(result).isSameAs(targets);
        }
    }
}
