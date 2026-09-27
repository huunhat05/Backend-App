package com.snaf.snaf_app.modules.coach.repository;

import com.snaf.snaf_app.modules.coach.entity.CoachMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CoachMessageRepository extends JpaRepository<CoachMessage, UUID> {

    /** 10 tin nhắn gần nhất (MỚI → CŨ) dùng làm hội thoại nhiều lượt gửi Gemini — xem contract. */
    List<CoachMessage> findTop10ByAccountIdOrderByCreatedAtDesc(UUID accountId);

    /** Trang đầu (không có cursor `before`) — MỚI → CŨ, limit+1 để biết hasMore. */
    List<CoachMessage> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    /** Trang tiếp theo — cursor = createdAt của tin nhắn cũ nhất đang có ở client. */
    List<CoachMessage> findByAccountIdAndCreatedAtLessThanOrderByCreatedAtDesc(
            UUID accountId, LocalDateTime createdAt, Pageable pageable);

    /** accountId luôn kèm điều kiện — dùng resolve createdAt của cursor `before` (404 nếu không thuộc account). */
    Optional<CoachMessage> findByIdAndAccountId(UUID id, UUID accountId);

    @Modifying
    @Query("delete from CoachMessage c where c.accountId = :accountId")
    void deleteAllByAccountId(@Param("accountId") UUID accountId);
}
