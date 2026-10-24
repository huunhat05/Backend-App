package com.snaf.snaf_app.modules.billing.repository;

import com.snaf.snaf_app.modules.billing.entity.PaymentOrder;
import com.snaf.snaf_app.modules.billing.enums.BillingCycle;
import com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, UUID> {

    Optional<PaymentOrder> findByIdAndAccountId(UUID id, UUID accountId);

    boolean existsByOrderCode(String orderCode);

    Optional<PaymentOrder> findByOrderCode(String orderCode);

    /**
     * GET /admin/payments/orders — created_at là giờ UTC naive (BaseEntity), cận trên loại trừ.
     * qLike rỗng = không lọc; khác rỗng → khớp mã đơn, email hoặc họ tên (đã lowercase, dạng %q%).
     */
    @Query("""
            select o from PaymentOrder o, com.snaf.snaf_app.modules.auth.entity.Account acc
            where acc.id = o.accountId
              and o.status in :statuses
              and o.createdAt >= :from and o.createdAt < :to
              and (:qLike = '' or upper(o.orderCode) like upper(:qLike) or lower(acc.email) like :qLike
                   or lower(acc.fullName) like :qLike)
            order by o.createdAt desc
            """)
    Page<PaymentOrder> search(@Param("statuses") Collection<PaymentOrderStatus> statuses,
                              @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to,
                              @Param("qLike") String qLike,
                              Pageable pageable);

    /**
     * Đơn chưa PAID tạo trong [from, to) (UTC naive) — gợi ý gán cho giao dịch UNMATCHED. Đơn
     * cùng số tiền lên đầu, rồi đơn tạo gần lúc tiền về nhất.
     */
    @Query("""
            select o from PaymentOrder o
            where o.status <> com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.PAID
              and o.createdAt >= :from and o.createdAt < :to
            order by abs(o.amount - :amount) asc, o.createdAt desc
            """)
    List<PaymentOrder> findMatchCandidates(@Param("amount") long amount,
                                           @Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to,
                                           Pageable pageable);

    List<PaymentOrder> findTop20ByAccountIdOrderByCreatedAtDesc(UUID accountId);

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

    /**
     * Mọi đơn PENDING đã quá hạn → EXPIRED trong 1 câu UPDATE (job định kỳ). Cùng điều kiện
     * với {@link #expireIfDue}: đơn webhook vừa set PAID không bị ghi đè.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PaymentOrder o
            set o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.EXPIRED,
                o.updatedAt = :updatedAt
            where o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.PENDING
              and o.expiresAt <= :now
            """)
    int expireAllDue(@Param("now") LocalDateTime now, @Param("updatedAt") LocalDateTime updatedAt);

    /** Account đã từng có đơn ở trạng thái này (kiểm tra đủ điều kiện giảm giá: PAID). */
    boolean existsByAccountIdAndStatus(UUID accountId, PaymentOrderStatus status);

    /**
     * Khi 1 đơn của account vừa PAID: hủy các đơn PENDING KHÁC có promo_code (nếu để lại, user có thể
     * trả tiếp đơn giảm giá thứ 2). Không clearAutomatically vì caller (settle) còn entity đang quản lý
     * chưa xong; flushAutomatically để đơn PAID được ghi trước.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update PaymentOrder o
            set o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.CANCELED,
                o.canceledAt = :now, o.updatedAt = :updatedAt
            where o.accountId = :accountId and o.id <> :paidOrderId
              and o.promoCode is not null
              and o.status = com.snaf.snaf_app.modules.billing.enums.PaymentOrderStatus.PENDING
            """)
    int cancelOtherPendingPromoOrders(@Param("accountId") UUID accountId, @Param("paidOrderId") UUID paidOrderId,
                                      @Param("now") LocalDateTime now, @Param("updatedAt") LocalDateTime updatedAt);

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
