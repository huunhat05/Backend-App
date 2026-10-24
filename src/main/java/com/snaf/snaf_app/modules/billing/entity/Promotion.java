package com.snaf.snaf_app.modules.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Chương trình khuyến mãi do admin bật/tắt. code cố định (vd FIRST_PURCHASE_MONTHLY); updatedAt theo giờ VN. */
@Entity
@Table(name = "promotions")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Promotion {

    public static final String FIRST_PURCHASE_MONTHLY = "FIRST_PURCHASE_MONTHLY";

    @Id
    @Column(name = "code", length = 50, nullable = false)
    private String code;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** 1..90. */
    @Column(name = "discount_percent", nullable = false)
    private int discountPercent;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;
}
