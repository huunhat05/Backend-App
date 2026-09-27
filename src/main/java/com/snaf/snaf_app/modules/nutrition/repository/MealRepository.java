package com.snaf.snaf_app.modules.nutrition.repository;

import com.snaf.snaf_app.modules.nutrition.entity.Meal;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MealRepository extends JpaRepository<Meal, UUID> {

    /**
     * Load tất cả meal (kèm items, 1 query duy nhất qua @EntityGraph JOIN FETCH) của account
     * trong 1 ngày — dùng cho GET /nutrition, tránh N+1 khi build 4 slot bữa ăn.
     */
    @EntityGraph(attributePaths = "items")
    List<Meal> findByAccountIdAndMealDate(UUID accountId, LocalDate mealDate);

    Optional<Meal> findByAccountIdAndMealDateAndMealType(UUID accountId, LocalDate mealDate, MealType mealType);

    /** accountId luôn kèm điều kiện — truy cập meal của account khác → rỗng → 404 (không lộ tồn tại). */
    Optional<Meal> findByIdAndAccountId(UUID id, UUID accountId);

    @EntityGraph(attributePaths = "items")
    Optional<Meal> findWithItemsByIdAndAccountId(UUID id, UUID accountId);

    /** Dùng cho AI Coach — tổng hợp 7 ngày gần nhất (xem CoachContextBuilder). */
    @EntityGraph(attributePaths = "items")
    List<Meal> findByAccountIdAndMealDateBetween(UUID accountId, LocalDate from, LocalDate to);
}
