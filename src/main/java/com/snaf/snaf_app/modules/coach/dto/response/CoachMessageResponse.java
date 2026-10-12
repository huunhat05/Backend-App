package com.snaf.snaf_app.modules.coach.dto.response;

import com.snaf.snaf_app.modules.coach.enums.CoachMessageRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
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
    /** Kèm offset múi giờ (vd 2026-10-12T07:52:00Z) — client tự đổi về giờ máy. */
    private OffsetDateTime createdAt;
}
