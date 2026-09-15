package com.snaf.snaf_app.modules.profile.repository;

import com.snaf.snaf_app.modules.profile.entity.HealthProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface HealthProfileRepository extends JpaRepository<HealthProfile, UUID> {

    Optional<HealthProfile> findByAccountId(UUID accountId);
}
