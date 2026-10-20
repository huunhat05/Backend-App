package com.snaf.snaf_app.modules.admin.services;

import com.snaf.snaf_app.modules.admin.dto.response.AdminUserDetailResponse;
import com.snaf.snaf_app.modules.admin.dto.response.AdminUserResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;

import java.util.UUID;

/** Nghiệp vụ cho /api/v1/admin/users (chỉ ADMIN — xem AdminUserController). */
public interface AdminUserService {

    PageResponse<AdminUserResponse> search(String q, String status, String plan, int page, int size);

    AdminUserDetailResponse getDetail(UUID accountId);

    AdminUserResponse lock(UUID accountId, UUID adminId);

    AdminUserResponse unlock(UUID accountId, UUID adminId);
}
