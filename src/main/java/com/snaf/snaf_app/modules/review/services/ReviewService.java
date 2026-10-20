package com.snaf.snaf_app.modules.review.services;

import com.snaf.snaf_app.modules.review.dto.request.SubmitReviewRequest;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.dto.response.ReviewSummaryResponse;
import com.snaf.snaf_app.shared.common.response.PageResponse;

import java.util.UUID;

/** Đánh giá app: user gửi/xem đánh giá của mình (/reviews/me), admin xem thống kê (/admin/reviews). */
public interface ReviewService {

    /** null nếu chưa đánh giá. */
    ReviewResponse getMine(UUID accountId);

    ReviewResponse submit(UUID accountId, SubmitReviewRequest request);

    PageResponse<ReviewResponse> search(String ratings, boolean withCommentOnly, String rawFrom, String rawTo,
                                        int page, int size);

    ReviewSummaryResponse summary(String rawFrom, String rawTo);
}
