package com.snaf.snaf_app.modules.admin.controller;

import com.snaf.snaf_app.modules.admin.dto.response.DashboardOverviewResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardRevenueResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardSubscribersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.DashboardUsersResponse;
import com.snaf.snaf_app.modules.admin.dto.response.ExpiringSubscriberResponse;
import com.snaf.snaf_app.modules.admin.services.AdminDashboardService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * Admin dashboard — CHỈ ADMIN. `from`/`to` là ngày (yyyy-MM-dd, lịch VN), mặc định đầu tháng →
 * hôm nay, tối đa 366 ngày. Chi phí AI chi tiết xem /admin/ai-usage, đánh giá xem /admin/reviews,
 * đối soát xem /admin/payments.
 */
@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    @GetMapping("/overview")
    public ResponseEntity<ApiResponse<DashboardOverviewResponse>> getOverview() {
        return ok("Lấy tổng quan thành công.", dashboardService.getOverview());
    }

    @GetMapping("/revenue")
    public ResponseEntity<ApiResponse<DashboardRevenueResponse>> getRevenue(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ok("Lấy thống kê doanh thu thành công.", dashboardService.getRevenue(from, to));
    }

    @GetMapping("/subscribers")
    public ResponseEntity<ApiResponse<DashboardSubscribersResponse>> getSubscribers(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "7") int expiringDays) {
        return ok("Lấy thống kê người dùng trả tiền thành công.",
                dashboardService.getSubscribers(from, to, expiringDays));
    }

    @GetMapping("/subscribers/expiring")
    public ResponseEntity<ApiResponse<PageResponse<ExpiringSubscriberResponse>>> getExpiring(
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok("Lấy danh sách sắp hết hạn Pro thành công.", dashboardService.getExpiring(days, page, size));
    }

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<DashboardUsersResponse>> getUsers(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ok("Lấy thống kê người dùng thành công.", dashboardService.getUsers(from, to));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String message, T result) {
        return ResponseEntity.ok(ApiResponse.<T>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
