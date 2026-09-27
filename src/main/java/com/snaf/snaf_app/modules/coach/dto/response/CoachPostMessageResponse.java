package com.snaf.snaf_app.modules.coach.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** POST /coach/messages — xem contract mục 3. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CoachPostMessageResponse {
    private CoachMessageResponse userMessage;
    private CoachMessageResponse assistantMessage;
    private int remainingToday;
}
