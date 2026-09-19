package com.snaf.snaf_app.modules.nutrition.dto.response;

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
