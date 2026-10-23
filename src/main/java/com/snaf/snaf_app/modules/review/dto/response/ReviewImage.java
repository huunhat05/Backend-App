package com.snaf.snaf_app.modules.review.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 1 ảnh đánh giá: key R2 + URL GET có chữ ký (hết hạn sau presign-ttl-minutes). */
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class ReviewImage {
    private String key;
    private String url;
}
