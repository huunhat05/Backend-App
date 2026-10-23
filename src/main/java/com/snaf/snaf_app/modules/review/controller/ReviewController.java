package com.snaf.snaf_app.modules.review.controller;

import com.snaf.snaf_app.modules.review.dto.request.SubmitReviewRequest;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.services.ReviewService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewImage;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.UUID;

/** User gửi/xem đánh giá app của chính mình. Mỗi account 1 đánh giá — gửi lại thì ghi đè. */
@RestController
@RequestMapping("/api/v1/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    /** result = null nếu chưa đánh giá. */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<ReviewResponse>> getMine(@AuthenticationPrincipal UUID accountId) {
        return ok("Lấy đánh giá thành công.", reviewService.getMine(accountId));
    }

    @PutMapping("/me")
    public ResponseEntity<ApiResponse<ReviewResponse>> submit(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody SubmitReviewRequest request) {
        return ok("Cảm ơn bạn đã đánh giá!", reviewService.submit(accountId, request));
    }

    /** Upload 1 ảnh (part "image") → key tmp + URL xem; key này gửi lại trong imageKeys của PUT /me. */
    @PostMapping(value = "/me/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReviewImage>> uploadImage(
            @AuthenticationPrincipal UUID accountId,
            @RequestPart(value = "image", required = false) MultipartFile image) {
        return ResponseEntity.ok(ApiResponse.<ReviewImage>builder()
                .message("Tải ảnh lên thành công.")
                .result(reviewService.uploadImage(accountId, image))
                .timestamp(LocalDateTime.now())
                .build());
    }

    private static ResponseEntity<ApiResponse<ReviewResponse>> ok(String message, ReviewResponse result) {
        return ResponseEntity.ok(ApiResponse.<ReviewResponse>builder()
                .message(message)
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
