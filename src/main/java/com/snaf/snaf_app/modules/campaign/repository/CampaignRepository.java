package com.snaf.snaf_app.modules.campaign.repository;

import com.snaf.snaf_app.modules.campaign.entity.Campaign;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CampaignRepository extends JpaRepository<Campaign, UUID> {

    Optional<Campaign> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<Campaign> findAllByOrderByCreatedAtDesc();

    List<Campaign> findAllByArchivedFalseOrderByCreatedAtDesc();
}
