package com.snaf.snaf_app.modules.aiusage.services;

import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageSummaryResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserLogsResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;

import java.util.UUID;

/** Nghiệp vụ cho /api/v1/admin/ai-usage (chỉ ADMIN — xem AdminAiUsageController). */
public interface AdminAiUsageService {

    AiUsageSummaryResponse getSummary(String rawFrom, String rawTo);

    PageResponse<AiUsageUserResponse> getUsers(String rawFrom, String rawTo, int page, int size, String sort);

    AiUsageUserLogsResponse getUserLogs(UUID accountId, String rawFrom, String rawTo, int page, int size);
}
