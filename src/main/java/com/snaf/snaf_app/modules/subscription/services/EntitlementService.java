package com.snaf.snaf_app.modules.subscription.services;

import com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig.PlanLimits;
import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import com.snaf.snaf_app.modules.subscription.enums.Plan;
import com.snaf.snaf_app.modules.subscription.enums.SubscriptionSource;

import java.time.LocalDate;
import java.util.UUID;

public interface EntitlementService {

    Plan currentPlan(UUID accountId);

    PlanLimits limits(UUID accountId);

    /** Gói Free chỉ xem/ghi nhật ký trong historyDays ngày gần nhất → 403 pro_required. */
    void assertHistoryAccess(UUID accountId, LocalDate date);

    EntitlementsResponse getEntitlements(UUID accountId);

    /** Admin cấp Pro tay (source = ADMIN), trả về gói sau khi cấp. */
    EntitlementsResponse grant(UUID accountId, int days, String note);

    /**
     * Cấp Pro với nguồn chỉ định (vd PAYMENT từ webhook SePay) — nối tiếp sau hạn xa nhất, khóa
     * dòng account. Không trả EntitlementsResponse để không phụ thuộc Redis (đọc quota) trong
     * transaction thanh toán.
     */
    void grant(UUID accountId, int days, SubscriptionSource source, String note);

    EntitlementsResponse revoke(UUID accountId);
}
