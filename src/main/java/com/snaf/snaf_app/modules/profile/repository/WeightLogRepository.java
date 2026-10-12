package com.snaf.snaf_app.modules.profile.repository;

import com.snaf.snaf_app.modules.profile.entity.WeightLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WeightLogRepository extends JpaRepository<WeightLog, UUID> {

    Optional<WeightLog> findByAccountIdAndLogDate(UUID accountId, LocalDate logDate);

    /** Dùng để xác định "ngày log mới nhất của account" (PUT /weights/{date}, xem contract). */
    Optional<WeightLog> findFirstByAccountIdOrderByLogDateDesc(UUID accountId);

    /** Vài log cân nặng gần nhất — dùng cho context AI Coach (xem CoachContextBuilder). */
    List<WeightLog> findTop5ByAccountIdOrderByLogDateDesc(UUID accountId);

    /** Log cân nặng trong 1 khoảng ngày — dùng cho tổng quan tháng (GET /nutrition/month). */
    List<WeightLog> findByAccountIdAndLogDateBetween(UUID accountId, LocalDate from, LocalDate to);

    /** Toàn bộ log cân nặng của account — dùng cho trang chủ (điểm, huy hiệu). */
    List<WeightLog> findByAccountId(UUID accountId);
}
