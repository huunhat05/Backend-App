package com.snaf.snaf_app.modules.profile.services;

import com.snaf.snaf_app.modules.profile.dto.request.UpdateProfileRequest;
import com.snaf.snaf_app.modules.profile.dto.request.UpdateWeightRequest;
import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.dto.response.WeightLogResponse;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;

import java.util.UUID;

public interface ProfileService {

    ProfileResponse getProfile(UUID accountId);

    ProfileResponse updateProfile(UUID accountId, UpdateProfileRequest request);

    WeightLogResponse updateWeight(UUID accountId, String rawDate, UpdateWeightRequest request);

    /**
     * Mục tiêu dinh dưỡng hiện tại của account theo hồ sơ sức khỏe (null nếu hồ sơ chưa
     * hoàn thiện) — dùng lại cho GET /nutrition (B2), tránh lặp logic tính targets ở module nutrition.
     */
    TargetsResponse getCurrentTargets(UUID accountId);
}
