package com.snaf.snaf_app.modules.nutrition.dto.response;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Kết quả AI phân tích ảnh — chỉ là GỢI Ý, chưa lưu gì. Client cho user xác nhận/sửa rồi mới
 * gửi items sang POST /meals. Các field của {@link Item} khớp MealItemRequest để đẩy thẳng sang.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FoodAnalysisResponse {

    /** false → ảnh không có đồ ăn/thức uống nhận diện được (items rỗng). */
    private boolean food;

    /** Mô tả ngắn cả đĩa/bữa ăn (tiếng Việt), có thể null. */
    private String description;

    private List<Item> items;

    /**
     * Key ảnh đã upload tạm lên R2 (tmp/{accountId}/{uuid}.{ext}), null nếu food=false, storage
     * đang tắt hoặc upload lỗi. Client gửi lại key này trong POST /meals (field imageKey) để
     * ảnh được "chốt" (promote) vào meal — KHÔNG phải URL, chỉ là object key.
     */
    private String imageKey;

    /**
     * Nhãn đặc điểm bữa ăn do AI chọn (tập giá trị cố định, xem {@link com.snaf.snaf_app.shared.common.enums.FoodFlag}) —
     * giá trị lạ đã bị lọc bỏ khi parse. Được cache cùng ảnh (xem PROMPT_HASH).
     */
    private List<String> flags;

    /** 1 câu bình luận thân thiện của AI về bữa ăn (≤ 120 ký tự), null nếu food=false. Được cache cùng ảnh. */
    private String comment;

    /**
     * Điểm chất lượng dinh dưỡng của món (0–15) do AI chấm — dùng cho thành phần QUALITY của
     * {@link com.snaf.snaf_app.shared.common.nutrition.MealScoreCalculator}, KHÔNG xét khẩu
     * phần/tổng calo (công thức đã lo phần đó). null nếu food=false hoặc model không trả field
     * này. Được cache cùng ảnh (xem PROMPT_HASH) — cache cũ trước khi có field này → null (rule
     * theo flags tự động thay thế, xem MealScoreCalculator).
     */
    private Integer quality;

    /** mealType đã dùng để chấm điểm — param client gửi, hoặc suy từ giờ VN nếu thiếu. KHÔNG cache (phụ thuộc giờ gọi). */
    private MealType mealType;

    /** null nếu food=false hoặc user chưa có targets (hồ sơ chưa hoàn thiện). KHÔNG cache (phụ thuộc user/giờ). */
    private MealScore score;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Item {
        private String name;
        private Double quantity;
        private String unit;
        private Double calories;
        private Double proteinG;
        private Double fatG;
        private Double carbsG;
    }
}
