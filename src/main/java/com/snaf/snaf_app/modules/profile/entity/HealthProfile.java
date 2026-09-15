package com.snaf.snaf_app.modules.profile.entity;

import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.UUID;

/**
 * Hồ sơ sức khỏe (B1) — 1 account tối đa 1 dòng (account_id UNIQUE).
 * fullName/dob/gender vẫn nằm ở accounts (không nhân bản, xem contract).
 * Cột chỉ dùng UUID account_id thô (không @ManyToOne tới Account) — module profile
 * không cần load cả Account entity để ghi/đọc hồ sơ, tránh phụ thuộc ngược vào module auth.
 */
@Entity
@Table(name = "health_profiles")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class HealthProfile extends BaseEntity {

    @Column(name = "account_id", nullable = false, unique = true)
    private UUID accountId;

    @Column(name = "height_cm")
    private Double heightCm;

    @Column(name = "weight_kg")
    private Double weightKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_level", length = 20)
    private ActivityLevel activityLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "goal", length = 10)
    private Goal goal;

    @Column(name = "target_weight_kg")
    private Double targetWeightKg;
}
