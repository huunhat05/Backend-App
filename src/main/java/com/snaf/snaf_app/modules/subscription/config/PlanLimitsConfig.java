package com.snaf.snaf_app.modules.subscription.config;

import com.snaf.snaf_app.modules.subscription.enums.Plan;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Giới hạn theo gói — xem app.plans trong application.yaml. Đổi số thì chỉ cần sửa .env rồi
 * deploy BE, app không cần build lại (FE đọc từ GET /me/entitlements).
 * historyDays/coachHistoryDays = 0 nghĩa là không giới hạn.
 */
@Getter
@Component
public class PlanLimitsConfig {

    @Value("${app.plans.free.photo-analysis-daily:3}")
    private int freePhotoAnalysisDaily;
    @Value("${app.plans.free.suggestion-daily:1}")
    private int freeSuggestionDaily;
    @Value("${app.plans.free.coach-daily:5}")
    private int freeCoachDaily;
    @Value("${app.plans.free.history-days:30}")
    private int freeHistoryDays;
    @Value("${app.plans.free.coach-history-days:7}")
    private int freeCoachHistoryDays;

    @Value("${app.plans.pro.photo-analysis-daily:30}")
    private int proPhotoAnalysisDaily;
    @Value("${app.plans.pro.suggestion-daily:20}")
    private int proSuggestionDaily;
    @Value("${app.plans.pro.coach-daily:20}")
    private int proCoachDaily;

    public PlanLimits limitsOf(Plan plan) {
        if (plan == Plan.PRO) {
            return new PlanLimits(proPhotoAnalysisDaily, proSuggestionDaily, proCoachDaily, 0, 0);
        }
        return new PlanLimits(freePhotoAnalysisDaily, freeSuggestionDaily, freeCoachDaily,
                freeHistoryDays, freeCoachHistoryDays);
    }

    public record PlanLimits(int photoAnalysisDaily, int suggestionDaily, int coachDaily,
                             int historyDays, int coachHistoryDays) {
    }
}
