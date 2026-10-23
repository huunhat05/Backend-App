package com.snaf.snaf_app.modules.campaign.controller;

import com.snaf.snaf_app.modules.campaign.dto.request.CampaignCreateRequest;
import com.snaf.snaf_app.modules.campaign.dto.request.CampaignUpdateRequest;
import com.snaf.snaf_app.modules.campaign.dto.response.AcquisitionResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignDetailResponse;
import com.snaf.snaf_app.modules.campaign.dto.response.CampaignSummaryResponse;
import com.snaf.snaf_app.modules.campaign.services.AdminCampaignService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Chiến dịch marketing cho admin — CHỈ ADMIN. `from`/`to` là ngày (yyyy-MM-dd, lịch VN), mặc định
 * đầu tháng → hôm nay, tối đa 366 ngày (xem AdminDateRange).
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminCampaignController {

    private final AdminCampaignService campaignService;

    @GetMapping("/campaigns")
    public ResponseEntity<ApiResponse<List<CampaignSummaryResponse>>> list(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "false") boolean includeArchived) {
        return ok(HttpStatus.OK, "Lấy danh sách chiến dịch thành công.",
                campaignService.list(from, to, includeArchived));
    }

    @PostMapping("/campaigns")
    public ResponseEntity<ApiResponse<CampaignDetailResponse>> create(
            @Valid @RequestBody CampaignCreateRequest request) {
        return ok(HttpStatus.OK, "Tạo chiến dịch thành công.", campaignService.create(request));
    }

    @PutMapping("/campaigns/{id}")
    public ResponseEntity<ApiResponse<CampaignDetailResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody CampaignUpdateRequest request) {
        return ok(HttpStatus.OK, "Cập nhật chiến dịch thành công.", campaignService.update(id, request));
    }

    @GetMapping("/campaigns/{id}")
    public ResponseEntity<ApiResponse<CampaignDetailResponse>> detail(
            @PathVariable UUID id,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ok(HttpStatus.OK, "Lấy chi tiết chiến dịch thành công.", campaignService.getDetail(id, from, to));
    }

    @GetMapping("/acquisition")
    public ResponseEntity<ApiResponse<AcquisitionResponse>> acquisition(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ok(HttpStatus.OK, "Lấy thống kê nguồn đăng ký thành công.", campaignService.acquisition(from, to));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(HttpStatus status, String message, T result) {
        return ResponseEntity.status(status).body(ApiResponse.<T>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
