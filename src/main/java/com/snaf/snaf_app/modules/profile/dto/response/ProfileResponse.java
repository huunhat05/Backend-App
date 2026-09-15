package com.snaf.snaf_app.modules.profile.dto.response;

import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** GET /profile, PUT /profile response — xem contract B1. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ProfileResponse {

    private String fullName;
    private String email;
    private LocalDate dob;
    private Integer age;
    private Gender gender;
    private Double heightCm;
    private Double weightKg;
    private ActivityLevel activityLevel;
    private Goal goal;
    private Double targetWeightKg;
    private boolean completed;
    private TargetsResponse targets;
}
