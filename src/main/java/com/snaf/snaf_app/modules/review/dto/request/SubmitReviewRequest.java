package com.snaf.snaf_app.modules.review.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** PUT /api/v1/reviews/me — tạo mới hoặc ghi đè đánh giá của chính mình. */
@Getter
@Setter
public class SubmitReviewRequest {
    @NotNull
    @Min(1)
    @Max(5)
    private Integer rating;

    @Size(max = 1000)
    private String comment;

    @Size(max = 30)
    private String appVersion;

    @Pattern(regexp = "(?i)android|ios|web", message = "platform phải là android, ios hoặc web")
    private String platform;

    /**
     * null = giữ nguyên ảnh hiện có (client cũ); ngược lại là danh sách ảnh CUỐI CÙNG (giữ thứ tự,
     * [] = xóa hết). Mỗi key là ảnh đang có của review này (reviews/{accountId}/…) hoặc ảnh tạm
     * vừa upload của chính account (tmp/{accountId}/…).
     */
    @Size(max = 3, message = "Tối đa 3 ảnh")
    private List<String> imageKeys;
}
