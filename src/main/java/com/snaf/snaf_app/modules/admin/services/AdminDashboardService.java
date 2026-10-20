package com.snaf.snaf_app.modules.admin.services;

import com.snaf.snaf_app.modules.admin.dto.response.DashboardOverviewResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardRevenueResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardSubscribersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardUsersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.ExpiringSubscriberResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;

/** Nghiệp vụ cho /api/v1/admin/dashboard (chỉ ADMIN — xem AdminDashboardController). */
public interface AdminDashboardService {

    DashboardOverviewResponse getOverview();

    DashboardRevenueResponse getRevenue(String rawFrom, String rawTo);

    DashboardSubscribersResponse getSubscribers(String rawFrom, String rawTo, int expiringDays);

    PageResponse<ExpiringSubscriberResponse> getExpiring(int days, int page, int size);

    DashboardUsersResponse getUsers(String rawFrom, String rawTo);
}
