package com.snaf.snaf_app.modules.auth.repository;

import com.snaf.snaf_app.modules.auth.entity.Account;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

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

    /**
     * Tìm account đã liên kết với 1 google_id cụ thể — dùng để chặn tạo account mới
     * trùng google_id (vi phạm unique index uq_accounts_google_id) khi Google account
     * đó đã được liên kết với 1 email KHÁC trong hệ thống (vd user đổi email chính
     * trên Google). Không cần EntityGraph roles vì chỉ dùng để check tồn tại.
     */
    Optional<Account> findByGoogleId(String googleId);

    /**
     * SELECT ... FOR UPDATE trên dòng account — dùng để tuần tự hóa grant/revoke Pro đồng thời
     * của cùng 1 account (phải gọi trong transaction). Rỗng nếu account không tồn tại.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);
}
