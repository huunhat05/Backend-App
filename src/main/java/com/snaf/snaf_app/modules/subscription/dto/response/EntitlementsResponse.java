package com.snaf.snaf_app.modules.subscription.dto.response;

import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * GET /me/entitlements — gói hiện tại + hạn mức hôm nay. historyDays/coachHistoryDays = 0
 * nghĩa là không giới hạn. FE dùng để hiện "còn x lượt" và khoá ngày cũ trước khi gọi API.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class EntitlementsResponse {
    private Plan plan;
    /** null nếu FREE. */
    private SubscriptionSource source;
    /** null nếu FREE. */
    private LocalDateTime expiresAt;
    private Quota photoAnalysis;
    private Quota suggestion;
    private Quota coach;
    private int historyDays;
    private int coachHistoryDays;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Quota {
        private int limit;
        private int used;
        private int remaining;
    }
}
