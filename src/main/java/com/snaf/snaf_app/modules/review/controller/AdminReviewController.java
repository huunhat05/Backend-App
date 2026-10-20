package com.snaf.snaf_app.modules.review.controller;

import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewSummaryResponse;
import com.snaf.snaf_app.modules.review.services.ReviewService;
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
 * Đánh giá app cho admin. /summary: `from`/`to` mặc định đầu tháng → hôm nay (lịch VN).
 * Danh sách: không truyền ngày = mọi thời điểm; `rating` nhiều giá trị cách dấu phẩy (vd 1,2).
 */
@RestController
@RequestMapping("/api/v1/admin/reviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminReviewController {

    private final ReviewService reviewService;

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<ReviewSummaryResponse>> summary(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ResponseEntity.ok(ApiResponse.<ReviewSummaryResponse>builder()
                .message("Lấy thống kê đánh giá thành công.")
                .result(reviewService.summary(from, to))
                .timestamp(LocalDateTime.now())
                .build());
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ReviewResponse>>> search(
            @RequestParam(required = false) String rating,
            @RequestParam(defaultValue = "false") boolean withComment,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.<PageResponse<ReviewResponse>>builder()
                .message("Lấy danh sách đánh giá thành công.")
                .result(reviewService.search(rating, withComment, from, to, page, size))
                .timestamp(LocalDateTime.now())
                .build());
    }
}
