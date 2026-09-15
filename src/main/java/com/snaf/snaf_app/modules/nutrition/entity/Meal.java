package com.snaf.snaf_app.modules.nutrition.entity;

import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 1 bữa ăn của 1 account trong 1 ngày (B2) — unique (account_id, meal_date, meal_type):
 * mỗi (ngày, loại bữa) tối đa 1 meal. Meal là aggregate root của MealItem — mọi thao tác
 * item (thêm/sửa/xóa) đi qua Meal (cascade ALL + orphanRemoval); hết món thì service xóa
 * luôn meal (xem MealServiceImpl).
 */
@Entity
@Table(name = "meals")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Meal extends BaseEntity {

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "meal_date", nullable = false)
    private LocalDate mealDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 10)
    private MealType mealType;

    @Column(name = "eaten_time")
    private LocalTime eatenTime;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 10)
    @Builder.Default
    private MealSource source = MealSource.MANUAL;

    @OneToMany(mappedBy = "meal", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Builder.Default
    private List<MealItem> items = new ArrayList<>();
}
