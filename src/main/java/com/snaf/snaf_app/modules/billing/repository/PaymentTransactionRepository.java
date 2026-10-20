package com.snaf.snaf_app.modules.billing.repository;

import com.snaf.snaf_app.modules.billing.entity.PaymentTransaction;
import com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {

    boolean existsBySepayId(Long sepayId);

    /** SELECT ... FOR UPDATE — admin xử lý tay, chặn 2 admin resolve cùng 1 giao dịch. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PaymentTransaction t where t.id = :id")
    Optional<PaymentTransaction> findByIdForUpdate(@Param("id") UUID id);

    /**
     * GET /admin/payments/transactions — created_at là giờ UTC naive (BaseEntity), cận trên loại trừ.
     * onlyUnresolved = true → chỉ giao dịch chưa có resolution.
     */
    @Query("""
            select t from PaymentTransaction t
            where t.status in :statuses
              and t.createdAt >= :from and t.createdAt < :to
              and (:onlyUnresolved = false or t.resolution is null)
            order by t.createdAt desc
            """)
    Page<PaymentTransaction> search(@Param("statuses") Collection<PaymentTransactionStatus> statuses,
                                    @Param("onlyUnresolved") boolean onlyUnresolved,
                                    @Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to,
                                    Pageable pageable);

    /**
     * Badge "cần xử lý": số giao dịch + tổng tiền đang treo chưa resolve (mọi thời điểm). OVERPAID
     * chỉ tính phần dư (phần còn lại đã thành doanh thu của đơn).
     */
    @Query("""
            select count(t) as count,
                   coalesce(sum(case when t.status = com.snaf.snaf_app.modules.billing.enums.PaymentTransactionStatus.OVERPAID
                                     then t.amount - coalesce(o.amount, 0) else t.amount end), 0) as amount
            from PaymentTransaction t
            left join PaymentOrder o on o.id = t.orderId
            where t.status in :statuses and t.resolution is null
            """)
    PendingReconciliationView countUnresolved(@Param("statuses") Collection<PaymentTransactionStatus> statuses);

    List<PaymentTransaction> findByOrderIdOrderByCreatedAtAsc(UUID orderId);

    interface PendingReconciliationView {
        Long getCount();

        Long getAmount();
    }
}
