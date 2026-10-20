package com.snaf.snaf_app.modules.admin.dto.response;

import com.snaf.snaf_app.modules.auth.enums.AccountStatus;
import com.snaf.snaf_app.modules.subscription.enums.Plan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/** 1 dòng GET /api/v1/admin/users. createdAt là giờ UTC (BaseEntity), proExpiresAt là giờ VN. */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AdminUserResponse {

    private UUID id;
    private String email;
    private String fullName;
    private AccountStatus status;
    private boolean google;
    private LocalDateTime createdAt;

    private Plan plan;
    private LocalDateTime proExpiresAt;

    private long paidOrders;
    private long totalPaid;
}
