package com.snaf.snaf_app.modules.campaign.repository;

import com.snaf.snaf_app.modules.campaign.entity.CampaignLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CampaignLinkRepository extends JpaRepository<CampaignLink, UUID> {

    List<CampaignLink> findByCampaignId(UUID campaignId);
}
