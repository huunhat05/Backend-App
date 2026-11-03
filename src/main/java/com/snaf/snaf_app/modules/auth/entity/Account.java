package com.snaf.snaf_app.modules.auth.entity;

import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "accounts")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Account extends BaseEntity {

    @Column(name = "email", nullable = false)
    private String email; // luôn lowercase trước khi lưu (unique index trên LOWER(email))

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private AccountStatus status = AccountStatus.UNVERIFIED;

    @Column(name = "full_name", length = 100)
    private String fullName;

    @Column(name = "dob")
    private LocalDate dob;

    @Column(name = "gender", length = 10)
    private String gender;

    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    // Chỉ có giá trị với account đăng nhập qua Google (Sign in with Google).
    // null → account đăng nhập bằng email/password thông thường.
    @Column(name = "google_id")
    private String googleId;

    // Nguồn đăng ký (first-touch) — chỉ ghi lúc TẠO account, xem CampaignAttributionService.
    @Column(name = "acq_campaign_id")
    private UUID acqCampaignId;

    @Column(name = "acq_platform", length = 20)
    private String acqPlatform;

    @Column(name = "acq_click_id")
    private UUID acqClickId;

    @Column(name = "acq_source", length = 100)
    private String acqSource;

    @Column(name = "acq_medium", length = 100)
    private String acqMedium;

    @Column(name = "acq_campaign", length = 100)
    private String acqCampaign;

    // true: attribution được gán lúc ĐĂNG NHẬP (account cũ) — không tính là đăng ký mới trong thống kê.
    @Column(name = "acq_via_login", nullable = false)
    @Builder.Default
    private boolean acqViaLogin = false;

    // Thời điểm gán chiến dịch (UTC naive, giống created_at).
    @Column(name = "acq_attributed_at")
    private LocalDateTime acqAttributedAt;

    // LAZY (default): các query account thường (verify OTP, resend, check tồn tại)
    // không cần roles. Path cần roles (login/refresh → sinh JWT) dùng
    // findWithRolesBy... (@EntityGraph) trong AccountRepository.
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "account_roles",
            joinColumns = @JoinColumn(name = "account_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();
}
