package com.snaf.snaf_app.modules.subscription.repository;

import com.snaf.snaf_app.modules.subscription.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

    /** Dòng còn hiệu lực có hạn xa nhất (gói Pro hiện tại), nếu có. */
    @Query("""
            select s from Subscription s
            where s.accountId = :accountId and s.revokedAt is null
              and s.startsAt <= :now and s.expiresAt > :now
            order by s.expiresAt desc limit 1
            """)
    Optional<Subscription> findActive(@Param("accountId") UUID accountId, @Param("now") LocalDateTime now);

    /** Hạn cuối xa nhất của các dòng chưa bị thu hồi và chưa hết hạn (hết phủ sóng Pro), nếu có. */
    @Query("""
            select max(s.expiresAt) from Subscription s
            where s.accountId = :accountId and s.revokedAt is null and s.expiresAt > :now
            """)
    Optional<LocalDateTime> findCoverageEnd(@Param("accountId") UUID accountId, @Param("now") LocalDateTime now);

    /** Các dòng chưa bị thu hồi và chưa hết hạn — dùng khi admin thu hồi Pro. */
    @Query("""
            select s from Subscription s
            where s.accountId = :accountId and s.revokedAt is null and s.expiresAt > :now
            """)
    List<Subscription> findNotExpired(@Param("accountId") UUID accountId, @Param("now") LocalDateTime now);
}
