package com.snaf.snaf_app.modules.aiusage.dto.response;

import com.snaf.snaf_app.shared.common.response.PageResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** GET /api/v1/admin/ai-usage/users/{accountId}/logs. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageUserLogsResponse {

    private AiUsageAccountResponse user;
    private AiUsageUserResponse totals;
    private PageResponse<AiUsageLogItemResponse> logs;
}
