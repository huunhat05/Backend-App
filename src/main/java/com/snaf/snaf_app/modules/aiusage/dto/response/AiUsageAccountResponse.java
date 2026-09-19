package com.snaf.snaf_app.modules.aiusage.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Thông tin account rút gọn, nhúng trong AiUsageUserLogsResponse.user. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiUsageAccountResponse {

    private UUID accountId;
    private String email;
    private String fullName;
}
