package com.snaf.snaf_app.modules.auth.repository;

import com.snaf.snaf_app.modules.auth.entity.Account;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID> {

    // So khớp theo LOWER(email) để dùng đúng unique index uq_accounts_email
    // (index trên LOWER(email)); derived query "email = ?" sẽ không dùng được
    // index này và bị seq scan khi bảng lớn. Email vốn đã lowercase ở service,
    // LOWER(:email) chỉ là chốt an toàn.
    @Query("SELECT a FROM Account a WHERE LOWER(a.email) = LOWER(:email)")
    Optional<Account> findByEmail(@Param("email") String email);

    /**
     * Fetch kèm roles (JOIN FETCH) — dùng cho path cần sinh JWT (login).
     * roles là LAZY nên BẮT BUỘC dùng method này khi sẽ đọc account.getRoles()
     * ngoài transaction, tránh LazyInitializationException.
     * Cũng so khớp LOWER(email) để tận dụng index uq_accounts_email.
     */
    @EntityGraph(attributePaths = "roles")
    @Query("SELECT a FROM Account a WHERE LOWER(a.email) = LOWER(:email)")
    Optional<Account> findWithRolesByEmail(@Param("email") String email);

    /** Như {@link #findWithRolesByEmail} nhưng theo id — dùng cho path refresh token. */
    @EntityGraph(attributePaths = "roles")
    Optional<Account> findWithRolesById(UUID id);
}
