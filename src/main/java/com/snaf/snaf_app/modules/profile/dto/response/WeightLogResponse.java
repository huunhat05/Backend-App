package com.snaf.snaf_app.modules.profile.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** PUT /weights/{date} response — xem contract B1. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WeightLogResponse {

    private LocalDate date;
    private Double weightKg;
}
