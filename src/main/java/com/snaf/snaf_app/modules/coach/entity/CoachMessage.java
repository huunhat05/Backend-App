package com.snaf.snaf_app.modules.coach.entity;

import com.snaf.snaf_app.modules.coach.enums.CoachMessageRole;
import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.UUID;

/**
 * 1 tin nhắn trong lịch sử chat AI Coach của 1 account (bảng {@code coach_messages}, V8) —
 * xem contract mục 3. createdAt (BaseEntity) là mốc sắp xếp/cursor phân trang (GET /coach/messages).
 */
@Entity
@Table(name = "coach_messages")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class CoachMessage extends BaseEntity {

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 10)
    private CoachMessageRole role;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;
}
