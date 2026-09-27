package com.snaf.snaf_app.modules.nutrition.services;

import com.snaf.snaf_app.modules.nutrition.dto.response.FoodAnalysisResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

public interface FoodAnalysisService {

    /**
     * Phân tích ảnh món ăn: validate ảnh (loại/kích thước/nội dung thật sự là ảnh), kiểm tra
     * giới hạn lượt phân tích/ngày của account, gọi Gemini, trả danh sách món + ước tính dinh
     * dưỡng + điểm bữa ăn (score). KHÔNG lưu gì vào DB (ảnh chỉ được upload TẠM lên storage, xem
     * {@link FoodAnalysisResponse#getImageKey()}).
     *
     * @param note              ghi chú tùy chọn của user cho AI (khẩu phần, cách chế biến...), tối đa 200 ký tự
     * @param requestedMealType mealType client gửi (optional) — null → suy từ giờ VN hiện tại
     */
    FoodAnalysisResponse analyze(UUID accountId, MultipartFile image, String note, MealType requestedMealType);
}
