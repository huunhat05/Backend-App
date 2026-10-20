package com.snaf.snaf_app.modules.admin.dto.response;

import com.snaf.snaf_app.modules.billing.dto.response.AdminPaymentOrderResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.subscription.dto.response.EntitlementsResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * GET /api/v1/admin/users/{id} — thông tin account + gói hiện tại + 20 đơn gần nhất + đánh giá.
 * Cấp/thu hồi Pro tay dùng /admin/subscriptions/{accountId}.
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AdminUserDetailResponse {

    private AdminUserResponse user;
    private LocalDate dob;
    private String gender;
    private Set<String> roles;
    private LocalDateTime emailVerifiedAt;

    private EntitlementsResponse entitlements;
    private List<AdminPaymentOrderResponse> recentOrders;
    /** null nếu chưa đánh giá. */
    private ReviewResponse review;
}
