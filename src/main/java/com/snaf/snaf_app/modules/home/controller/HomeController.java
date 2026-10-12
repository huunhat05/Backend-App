package com.snaf.snaf_app.modules.home.controller;

import com.snaf.snaf_app.modules.home.dto.response.HomeSummaryResponse;
import com.snaf.snaf_app.modules.home.services.HomeService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** Trang chủ: tóm tắt hôm nay + chuỗi ngày, điểm, nhiệm vụ, huy hiệu, nhận xét. Yêu cầu đăng nhập. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homeService;

    /** `date` nhận String thô, parse thủ công trong service để trả đúng mã invalid_date. */
    @GetMapping("/home")
    public ResponseEntity<ApiResponse<HomeSummaryResponse>> getHome(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam(required = false) String date) {
        HomeSummaryResponse result = homeService.getSummary(accountId, date);

        return ResponseEntity.ok(ApiResponse.<HomeSummaryResponse>builder()
                .message("Lấy dữ liệu trang chủ thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
