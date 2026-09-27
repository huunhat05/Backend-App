package com.snaf.snaf_app.modules.nutrition.entity;

import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "meal_items")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class MealItem extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meal_id", nullable = false)
    private Meal meal;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "quantity")
    private Double quantity;

    @Column(name = "unit", length = 20)
    private String unit;

    @Column(name = "calories", nullable = false)
    private Double calories;

    @Column(name = "protein_g", nullable = false)
    private Double proteinG;

    @Column(name = "fat_g", nullable = false)
    private Double fatG;

    @Column(name = "carbs_g", nullable = false)
    private Double carbsG;

    /**
     * Nhãn dinh dưỡng AI gán cho ảnh chứa món này (CSV tên FoodFlag, null = không có) —
     * dùng chấm điểm bữa đã lưu, xem FoodFlag#toCsv/#fromCsv.
     */
    @Column(name = "flags", length = 200)
    private String flags;

    /**
     * Điểm QUALITY (0–15) do AI chấm cho ảnh chứa món này (null = không có, vd món tạo thủ công
     * hoặc cache cũ trước khi có field này) — dùng thay công thức rule từ flags khi chấm điểm lại
     * bữa đã lưu, xem MealScoreCalculator/MealServiceImpl#toMealResponse.
     */
    @Column(name = "ai_quality")
    private Integer aiQuality;

    /** Thứ tự hiển thị trong bữa — món mới append cuối (position tăng dần), xem contract. */
    @Column(name = "position", nullable = false)
    private Integer position;
}
