package com.snaf.snaf_app.modules.campaign.entity;

import com.snaf.snaf_app.shared.infrastructure.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/** 1 chiến dịch marketing. slug bất biến vì đã nằm trong link đã phát hành. */
@Entity
@Table(name = "campaigns")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Campaign extends BaseEntity {

    @Column(name = "slug", nullable = false, length = 40, updatable = false)
    private String slug;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "destination_url", nullable = false, length = 500)
    private String destinationUrl;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "archived", nullable = false)
    private boolean archived;
}
