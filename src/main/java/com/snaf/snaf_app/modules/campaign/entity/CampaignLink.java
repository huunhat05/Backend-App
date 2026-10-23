package com.snaf.snaf_app.modules.campaign.entity;

import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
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

/** Link theo dõi của 1 chiến dịch trên 1 nền tảng; URL công khai là {public-api-base}/l/{code}. */
@Entity
@Table(name = "campaign_links")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class CampaignLink extends BaseEntity {

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private UUID campaignId;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false, length = 20, updatable = false)
    private CampaignPlatform platform;

    @Column(name = "code", nullable = false, length = 60, updatable = false)
    private String code;
}
