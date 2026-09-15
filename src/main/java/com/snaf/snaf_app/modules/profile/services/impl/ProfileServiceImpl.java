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
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.nutrition.NutritionTargetCalculator;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

/**
 * B1 — hồ sơ sức khỏe + nhật ký cân nặng.
 * fullName/dob/gender lưu ở accounts (module auth, KHÔNG nhân bản — xem contract),
 * phần còn lại (height/weight/activity/goal/targetWeight) lưu ở health_profiles (module này).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileServiceImpl implements ProfileService {

    private final AccountRepository accountRepository;
    private final HealthProfileRepository healthProfileRepository;
    private final WeightLogRepository weightLogRepository;
    private final NutritionTargetCalculator targetCalculator;

    @Override
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));
        HealthProfile healthProfile = healthProfileRepository.findByAccountId(accountId).orElse(null);

        return buildProfileResponse(account, healthProfile);
    }

    /**
     * Upsert accounts.full_name/dob/gender + health_profiles, đồng thời upsert weight_logs
     * cho "hôm nay" (zone server) với weightKg vừa gửi (xem contract).
     */
    @Override
    @Transactional
    public ProfileResponse updateProfile(UUID accountId, UpdateProfileRequest request) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_NOT_FOUND));

        if (request.getFullName() != null) {
            String trimmed = request.getFullName().trim();
            account.setFullName(trimmed.isEmpty() ? null : trimmed);
        }
        account.setDob(request.getDob());
        account.setGender(request.getGender().name());
        accountRepository.save(account);

        HealthProfile healthProfile = getOrCreateHealthProfile(accountId);
        healthProfile.setHeightCm(request.getHeightCm());
        healthProfile.setWeightKg(request.getWeightKg());
        healthProfile.setActivityLevel(request.getActivityLevel());
        healthProfile.setGoal(request.getGoal());
        healthProfile.setTargetWeightKg(request.getTargetWeightKg());
        healthProfileRepository.save(healthProfile);

        upsertWeightLog(accountId, DateUtils.today(), request.getWeightKg());

        log.info("Cập nhật hồ sơ sức khỏe: accountId={}", accountId);
        return buildProfileResponse(account, healthProfile);
    }

    @Override
    @Transactional
    public WeightLogResponse updateWeight(UUID accountId, String rawDate, UpdateWeightRequest request) {
        LocalDate date = DateUtils.parseAndValidate(rawDate);

        upsertWeightLog(accountId, date, request.getWeightKg());

        // "date >= ngày log mới nhất của account" — query LẠI sau khi đã upsert ở trên nên
        // bản ghi vừa lưu cũng được tính vào, so sánh đơn giản mà vẫn đúng ngữ nghĩa contract
        // (kể cả khi date đó chính là log mới nhất, >= đúng bằng nó).
        LocalDate latestLogDate = weightLogRepository.findFirstByAccountIdOrderByLogDateDesc(accountId)
                .map(WeightLog::getLogDate)
                .orElse(date);
        if (!date.isBefore(latestLogDate)) {
            HealthProfile healthProfile = getOrCreateHealthProfile(accountId);
            healthProfile.setWeightKg(request.getWeightKg());
            healthProfileRepository.save(healthProfile);
        }

        log.info("Cập nhật cân nặng ngày {}: accountId={}", date, accountId);
        return WeightLogResponse.builder()
                .date(date)
                .weightKg(request.getWeightKg())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public TargetsResponse getCurrentTargets(UUID accountId) {
        Account account = accountRepository.findById(accountId).orElse(null);
        if (account == null) {
            return null;
        }
        HealthProfile healthProfile = healthProfileRepository.findByAccountId(accountId).orElse(null);
        return computeTargetsIfCompleted(account, healthProfile);
    }

    private ProfileResponse buildProfileResponse(Account account, HealthProfile healthProfile) {
        Integer age = account.getDob() != null ? targetCalculator.calculateAge(account.getDob()) : null;
        Gender gender = account.getGender() != null ? Gender.valueOf(account.getGender()) : null;

        boolean completed = isCompleted(account, healthProfile);
        TargetsResponse targets = completed ? computeTargetsIfCompleted(account, healthProfile) : null;

        return ProfileResponse.builder()
                .fullName(account.getFullName())
                .email(account.getEmail())
                .dob(account.getDob())
                .age(age)
                .gender(gender)
                .heightCm(healthProfile != null ? healthProfile.getHeightCm() : null)
                .weightKg(healthProfile != null ? healthProfile.getWeightKg() : null)
                .activityLevel(healthProfile != null ? healthProfile.getActivityLevel() : null)
                .goal(healthProfile != null ? healthProfile.getGoal() : null)
                .targetWeightKg(healthProfile != null ? healthProfile.getTargetWeightKg() : null)
                .completed(completed)
                .targets(targets)
                .build();
    }

    /** completed = true khi dob, gender, heightCm, weightKg, activityLevel, goal đều != null. */
    private boolean isCompleted(Account account, HealthProfile healthProfile) {
        return account.getDob() != null
                && account.getGender() != null
                && healthProfile != null
                && healthProfile.getHeightCm() != null
                && healthProfile.getWeightKg() != null
                && healthProfile.getActivityLevel() != null
                && healthProfile.getGoal() != null;
    }

    private TargetsResponse computeTargetsIfCompleted(Account account, HealthProfile healthProfile) {
        if (!isCompleted(account, healthProfile)) {
            return null;
        }
        return targetCalculator.calculate(
                account.getDob(),
                Gender.valueOf(account.getGender()),
                healthProfile.getHeightCm(),
                healthProfile.getWeightKg(),
                healthProfile.getActivityLevel(),
                healthProfile.getGoal());
    }

    /**
     * Lấy dòng health_profiles của account, tạo mới (mọi field sức khỏe null) nếu chưa có.
     * B8-style: saveAndFlush trong try/catch DataIntegrityViolationException để bắt race
     * điều kiện tạo trùng account_id (unique) khi 2 request cùng account gọi đồng thời
     * (vd PUT /weights/{date} lần đầu của 1 account, gọi 2 lần gần như cùng lúc).
     */
    private HealthProfile getOrCreateHealthProfile(UUID accountId) {
        return healthProfileRepository.findByAccountId(accountId).orElseGet(() -> {
            HealthProfile created = HealthProfile.builder().accountId(accountId).build();
            try {
                return healthProfileRepository.saveAndFlush(created);
            } catch (DataIntegrityViolationException ex) {
                log.warn("Race điều kiện khi tạo health_profiles cho accountId={}: {}", accountId, ex.getMessage());
                return healthProfileRepository.findByAccountId(accountId).orElseThrow(() -> ex);
            }
        });
    }

    /**
     * Upsert weight_logs(account_id, log_date). B8-style race handling: 2 request cùng
     * account+date gọi đồng thời (vd double-tap PUT /weights/{date}) → request thua cuộc
     * bắt DataIntegrityViolationException, load lại rồi update thay vì rớt xuống 500.
     */
    private void upsertWeightLog(UUID accountId, LocalDate date, double weightKg) {
        WeightLog existing = weightLogRepository.findByAccountIdAndLogDate(accountId, date).orElse(null);
        if (existing != null) {
            existing.setWeightKg(weightKg);
            weightLogRepository.save(existing);
            return;
        }

        WeightLog created = WeightLog.builder()
                .accountId(accountId)
                .logDate(date)
                .weightKg(weightKg)
                .build();
        try {
            weightLogRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Race điều kiện khi tạo weight_logs cho accountId={}, date={}: {}", accountId, date, ex.getMessage());
            WeightLog raced = weightLogRepository.findByAccountIdAndLogDate(accountId, date).orElseThrow(() -> ex);
            raced.setWeightKg(weightKg);
            weightLogRepository.save(raced);
        }
    }
}
