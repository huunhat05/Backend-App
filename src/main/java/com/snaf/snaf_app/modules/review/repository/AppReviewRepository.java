package com.snaf.snaf_app.modules.review.repository;

import com.snaf.snaf_app.modules.review.entity.AppReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * updated_at/created_at là giờ UTC naive (BaseEntity) — mốc from/to truyền vào đã quy đổi UTC,
 * cận trên LOẠI TRỪ. "Thời điểm đánh giá" = COALESCE(updated_at, created_at).
 */
@Repository
public interface AppReviewRepository extends JpaRepository<AppReview, UUID> {

    Optional<AppReview> findByAccountId(UUID accountId);

    /** GET /admin/reviews — lọc theo số sao + khoảng ngày, mới nhất trước. */
    @Query("""
            select r from AppReview r
            where r.rating in :ratings
              and coalesce(r.updatedAt, r.createdAt) >= :from
              and coalesce(r.updatedAt, r.createdAt) < :to
              and (:withCommentOnly = false or (r.comment is not null and r.comment <> ''))
            order by coalesce(r.updatedAt, r.createdAt) desc
            """)
    Page<AppReview> search(@Param("ratings") Collection<Short> ratings,
                           @Param("withCommentOnly") boolean withCommentOnly,
                           @Param("from") LocalDateTime from,
                           @Param("to") LocalDateTime to,
                           Pageable pageable);

    /** [rating, count] cho mọi đánh giá hiện có. */
    @Query(value = "SELECT rating, COUNT(*) FROM app_reviews GROUP BY rating", nativeQuery = true)
    List<Object[]> overallDistribution();

    /** [count, avg, positive(4-5), negative(1-2)] trong khoảng [from, to). */
    @Query(value = """
            SELECT COUNT(*),
                   AVG(rating),
                   COUNT(*) FILTER (WHERE rating >= 4),
                   COUNT(*) FILTER (WHERE rating <= 2)
            FROM app_reviews
            WHERE COALESCE(updated_at, created_at) >= :from AND COALESCE(updated_at, created_at) < :to
            """, nativeQuery = true)
    List<Object[]> periodAggregate(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** [ngày VN, count, avg] — gộp theo lịch VN (quy đổi UTC → VN trước khi ::date). */
    @Query(value = """
            SELECT (COALESCE(updated_at, created_at) AT TIME ZONE 'UTC' AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS d,
                   COUNT(*), AVG(rating)
            FROM app_reviews
            WHERE COALESCE(updated_at, created_at) >= :from AND COALESCE(updated_at, created_at) < :to
            GROUP BY d
            ORDER BY d
            """, nativeQuery = true)
    List<Object[]> dailyAggregate(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
