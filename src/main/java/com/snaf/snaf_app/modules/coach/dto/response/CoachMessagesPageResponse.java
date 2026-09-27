package com.snaf.snaf_app.modules.coach.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** GET /coach/messages — items sắp xếp CŨ → MỚI trong trang (xem contract mục 3). */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CoachMessagesPageResponse {
    private List<CoachMessageResponse> items;
    private boolean hasMore;
    private int remainingToday;
    private long dailyLimit;
}
