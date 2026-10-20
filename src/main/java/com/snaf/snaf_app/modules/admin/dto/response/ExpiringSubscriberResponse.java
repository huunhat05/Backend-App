package com.snaf.snaf_app.modules.admin.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/** 1 dòng GET /api/v1/admin/dashboard/subscribers/expiring — expiresAt/lastPaidAt là giờ VN. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ExpiringSubscriberResponse {

    private UUID accountId;
    private String email;
    private String fullName;
    private LocalDateTime expiresAt;
    /** false = Pro do admin tặng, chưa từng trả tiền. */
    private boolean paying;
    private LocalDateTime lastPaidAt;
}
