package com.snaf.snaf_app.modules.coach.dto.response;

import com.snaf.snaf_app.modules.coach.enums.CoachMessageRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CoachMessageResponse {
    private UUID id;
    private CoachMessageRole role;
    private String content;
    private LocalDateTime createdAt;
}
