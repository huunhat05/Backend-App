package com.snaf.snaf_app.modules.billing.repository;

import com.snaf.snaf_app.modules.billing.entity.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, String> {
}
