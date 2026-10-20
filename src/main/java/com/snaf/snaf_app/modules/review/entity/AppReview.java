package com.snaf.snaf_app.modules.review.entity;

import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.UUID;

/**
 * Đánh giá app của 1 account (1–5 sao + bình luận). Mỗi account 1 dòng — đánh giá lại thì ghi đè,
 * updatedAt (UTC naive, BaseEntity) là thời điểm đánh giá gần nhất.
 */
@Entity
@Table(name = "app_reviews")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class AppReview extends BaseEntity {

    @Column(name = "account_id", nullable = false, unique = true)
    private UUID accountId;

    @Column(name = "rating", nullable = false)
    private short rating;

    @Column(name = "comment", length = 1000)
    private String comment;

    @Column(name = "app_version", length = 30)
    private String appVersion;

    /** android / ios / web — client tự gửi. */
    @Column(name = "platform", length = 20)
    private String platform;
}
