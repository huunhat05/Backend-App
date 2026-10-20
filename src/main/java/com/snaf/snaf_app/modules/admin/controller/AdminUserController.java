package com.snaf.snaf_app.modules.admin.controller;

import com.snaf.snaf_app.modules.admin.dto.response.AdminUserDetailResponse;
import com.snaf.snaf_app.modules.admin.dto.response.AdminUserResponse;
import com.snaf.snaf_app.modules.admin.services.AdminUserService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Quản lý user — CHỈ ADMIN. `q` tìm theo email/họ tên; `status` ACTIVE/UNVERIFIED/LOCKED (nhiều giá
 * trị cách dấu phẩy); `plan` PRO/FREE. Cấp/thu hồi Pro tay: /admin/subscriptions/{accountId}.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AdminUserResponse>>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String plan,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok("Lấy danh sách người dùng thành công.", adminUserService.search(q, status, plan, page, size));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<ApiResponse<AdminUserDetailResponse>> getDetail(@PathVariable UUID accountId) {
        return ok("Lấy chi tiết người dùng thành công.", adminUserService.getDetail(accountId));
    }

    @PostMapping("/{accountId}/lock")
    public ResponseEntity<ApiResponse<AdminUserResponse>> lock(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal UUID adminId) {
        return ok("Đã khóa tài khoản.", adminUserService.lock(accountId, adminId));
    }

    @PostMapping("/{accountId}/unlock")
    public ResponseEntity<ApiResponse<AdminUserResponse>> unlock(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal UUID adminId) {
        return ok("Đã mở khóa tài khoản.", adminUserService.unlock(accountId, adminId));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String message, T result) {
        return ResponseEntity.ok(ApiResponse.<T>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
