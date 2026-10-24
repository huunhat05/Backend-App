package com.snaf.snaf_app.modules.nutrition.repository;

import com.snaf.snaf_app.modules.nutrition.entity.Meal;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    /** 1 dòng cho mỗi món đã ghi — dùng gộp "món hay ăn" (GET /meals/frequent). */
    interface FoodRow {
        String getName();

        Double getQuantity();

        String getUnit();

        Double getCalories();

        Double getProteinG();

        Double getCarbsG();

        Double getFatG();

        LocalDate getMealDate();
    }

    /**
     * Các món của account trong khoảng ngày, MỚI NHẤT trước (ngày bữa, rồi thời điểm tạo món).
     * Lọc account + meal_date trước (khớp index uq_meals_account_date_type) rồi mới join items
     * (idx_meal_items_meal_id) — gộp theo tên ở service.
     */
    @Query("""
            select i.name as name, i.quantity as quantity, i.unit as unit,
                   i.calories as calories, i.proteinG as proteinG,
                   i.carbsG as carbsG, i.fatG as fatG, m.mealDate as mealDate
            from Meal m join m.items i
            where m.accountId = :accountId and m.mealDate between :from and :to
            order by m.mealDate desc, i.createdAt desc
            """)
    List<FoodRow> findFoodRows(@Param("accountId") UUID accountId,
                               @Param("from") LocalDate from,
                               @Param("to") LocalDate to);

    /** 1 dòng cho mỗi (ngày, loại bữa) có món — tổng macro đã cộng sẵn ở DB. */
    interface MealAggregate {
        LocalDate getMealDate();

        MealType getMealType();

        Double getCalories();

        Double getProteinG();

        Double getFatG();

        Double getCarbsG();
    }

    /**
     * Gộp toàn bộ nhật ký của account theo (ngày, loại bữa) — dùng cho trang chủ (điểm, chuỗi
     * ngày, huy hiệu). INNER JOIN items nên bữa rỗng không xuất hiện.
     */
    @Query("""
            select m.mealDate as mealDate, m.mealType as mealType,
                   sum(i.calories) as calories, sum(i.proteinG) as proteinG,
                   sum(i.fatG) as fatG, sum(i.carbsG) as carbsG
            from Meal m join m.items i
            where m.accountId = :accountId
            group by m.mealDate, m.mealType
            """)
    List<MealAggregate> aggregateByDateAndType(@Param("accountId") UUID accountId);
}
