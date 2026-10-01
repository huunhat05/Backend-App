package com.snaf.snaf_app.modules.subscription.entity;

import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;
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

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 1 dòng = 1 lần được cấp Pro. Còn hiệu lực khi revokedAt == null và startsAt <= now < expiresAt
 * (giờ VN, xem EntitlementServiceImpl). Không có dòng nào còn hiệu lực → FREE.
 */
@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Subscription extends BaseEntity {

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan", nullable = false, length = 20)
    private Plan plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private SubscriptionSource source;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "note", length = 255)
    private String note;
}
