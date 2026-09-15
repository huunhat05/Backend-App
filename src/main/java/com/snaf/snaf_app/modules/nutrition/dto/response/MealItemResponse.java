package com.snaf.snaf_app.modules.nutrition.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MealItemResponse {

    private UUID id;
    private String name;
    private Double quantity;
    private String unit;
    private Double calories;
    private Double proteinG;
    private Double fatG;
    private Double carbsG;
}
