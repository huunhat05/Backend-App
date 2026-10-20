package com.snaf.snaf_app.modules.admin.repository;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.UUID;

/** Tra cứu account cho admin (GET /admin/users) — tách khỏi AccountRepository của luồng auth. */
@Repository
public interface AdminAccountRepository extends JpaRepository<Account, UUID> {

    /**
     * qLike rỗng = không lọc; khác rỗng → khớp email/họ tên (dạng %q%, lowercase).
     * plan: "" (tất cả) | "PRO" (đang có gói còn hạn) | "FREE". nowVn: giờ VN (subscriptions).
     */
    @Query("""
            select a from Account a
            where a.status in :statuses
              and (:qLike = '' or lower(a.email) like :qLike or lower(a.fullName) like :qLike)
              and (:plan = ''
                   or (:plan = 'PRO' and exists (
                        select 1 from com.snaf.snaf_app.modules.subscription.entity.Subscription s
                        where s.accountId = a.id and s.revokedAt is null
                          and s.startsAt <= :nowVn and s.expiresAt > :nowVn))
                   or (:plan = 'FREE' and not exists (
                        select 1 from com.snaf.snaf_app.modules.subscription.entity.Subscription s
                        where s.accountId = a.id and s.revokedAt is null
                          and s.startsAt <= :nowVn and s.expiresAt > :nowVn)))
            order by a.createdAt desc
            """)
    Page<Account> search(@Param("statuses") Collection<AccountStatus> statuses,
                         @Param("qLike") String qLike,
                         @Param("plan") String plan,
                         @Param("nowVn") LocalDateTime nowVn,
                         Pageable pageable);
}
