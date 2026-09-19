package com.snaf.snaf_app.modules.aiusage.controller;

import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageSummaryResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserLogsResponse;
import com.snaf.snaf_app.modules.aiusage.dto.response.AiUsageUserResponse;
import com.snaf.snaf_app.modules.aiusage.services.AdminAiUsageService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Dashboard chi phí/sử dụng AI (Gemini) — CHỈ dành cho ADMIN. `from`/`to` là ngày (yyyy-MM-dd,
 * theo lịch VN), mặc định: đầu tháng hiện tại → hôm nay (VN). Xem AdminAiUsageServiceImpl.
 */
@RestController
@RequestMapping("/api/v1/admin/ai-usage")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAiUsageController {

    private final AdminAiUsageService adminAiUsageService;

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<AiUsageSummaryResponse>> getSummary(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        AiUsageSummaryResponse result = adminAiUsageService.getSummary(from, to);

        return ResponseEntity.ok(ApiResponse.<AiUsageSummaryResponse>builder()
                .message("Lấy thống kê sử dụng AI thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<PageResponse<AiUsageUserResponse>>> getUsers(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "cost") String sort) {
        PageResponse<AiUsageUserResponse> result = adminAiUsageService.getUsers(from, to, page, size, sort);

        return ResponseEntity.ok(ApiResponse.<PageResponse<AiUsageUserResponse>>builder()
                .message("Lấy danh sách sử dụng AI theo account thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @GetMapping("/users/{accountId}/logs")
    public ResponseEntity<ApiResponse<AiUsageUserLogsResponse>> getUserLogs(
            @PathVariable UUID accountId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        AiUsageUserLogsResponse result = adminAiUsageService.getUserLogs(accountId, from, to, page, size);

        return ResponseEntity.ok(ApiResponse.<AiUsageUserLogsResponse>builder()
                .message("Lấy lịch sử sử dụng AI của account thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
