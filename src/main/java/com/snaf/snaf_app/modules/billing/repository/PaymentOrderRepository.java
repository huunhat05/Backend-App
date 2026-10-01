package com.snaf.snaf_app.modules.billing.repository;

import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, UUID> {

    Optional<PaymentOrder> findByIdAndAccountId(UUID id, UUID accountId);

    boolean existsByOrderCode(String orderCode);

    /** Đơn PENDING còn hạn (sau mốc minExpiresAt) mới nhất của user cho 1 cycle — để tái sử dụng. */
    @Query("""
            select o from PaymentOrder o
            where o.accountId = :accountId and o.cycle = :cycle
              and o.status = :status and o.expiresAt > :minExpiresAt
            order by o.expiresAt desc limit 1
            """)
    Optional<PaymentOrder> findReusable(@Param("accountId") UUID accountId,
                                        @Param("cycle") BillingCycle cycle,
                                        @Param("status") PaymentOrderStatus status,
                                        @Param("minExpiresAt") LocalDateTime minExpiresAt);

    /** SELECT ... FOR UPDATE theo mã đơn — webhook khóa đơn trước khi cập nhật/cấp Pro. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PaymentOrder o where o.orderCode = :orderCode")
    Optional<PaymentOrder> findByOrderCodeForUpdate(@Param("orderCode") String orderCode);

    /**
     * PENDING → EXPIRED có điều kiện (UPDATE ... WHERE status = PENDING AND expires_at <= now):
     * nguyên tử ở DB, không ghi đè nếu webhook vừa set PAID song song.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PaymentOrder o
            set o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.EXPIRED,
                o.updatedAt = :updatedAt
            where o.id = :id
              and o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.PENDING
              and o.expiresAt <= :now
            """)
    int expireIfDue(@Param("id") UUID id, @Param("now") LocalDateTime now,
                    @Param("updatedAt") LocalDateTime updatedAt);

    /** PENDING → CANCELED có điều kiện (không đụng đơn đã PAID/EXPIRED/CANCELED). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PaymentOrder o
            set o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.CANCELED,
                o.canceledAt = :now, o.updatedAt = :updatedAt
            where o.id = :id and o.accountId = :accountId
              and o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.PENDING
            """)
    int cancelIfPending(@Param("id") UUID id, @Param("accountId") UUID accountId,
                        @Param("now") LocalDateTime now, @Param("updatedAt") LocalDateTime updatedAt);
}
