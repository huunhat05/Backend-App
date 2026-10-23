package com.snaf.snaf_app.modules.review.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 1 đánh giá. email/fullName chỉ điền ở API admin. createdAt/updatedAt là giờ UTC (BaseEntity).
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReviewResponse {

    private UUID id;
    private UUID accountId;
    private String email;
    private String fullName;

    private int rating;
    private String comment;
    private String appVersion;
    private String platform;

    /** Ảnh đính kèm theo thứ tự; [] nếu không có. url = null khi storage tắt. */
    private List<ReviewImage> images;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
