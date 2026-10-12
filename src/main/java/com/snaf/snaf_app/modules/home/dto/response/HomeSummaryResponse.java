package com.snaf.snaf_app.modules.home.dto.response;

import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/**
 * GET /home response — dữ liệu trang chủ: tóm tắt hôm nay, chuỗi ngày, điểm, nhiệm vụ
 * hằng ngày, huy hiệu và nhận xét của Coach. TẤT CẢ được suy ra từ nhật ký bữa ăn +
 * cân nặng sẵn có (không có bảng riêng) nên luôn khớp với dữ liệu thật.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class HomeSummaryResponse {

    private LocalDate date;
    private Today today;
    private Streak streak;
    private Points points;
    private List<Mission> missions;
    private List<Achievement> achievements;
    private Insight insight;

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Today {
        private MacroTotals totals;

        /** null nếu hồ sơ chưa hoàn thiện. */
        private TargetsResponse targets;

        /** Các bữa đã có món trong ngày — client dùng để chọn "bữa tiếp theo". */
        private List<MealType> loggedMealTypes;
        private boolean weightLogged;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Streak {
        /** Số ngày ghi liên tục tính tới hôm nay (hôm nay chưa ghi thì tính tới hôm qua). */
        private int current;
        private int best;
        private boolean loggedToday;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Points {
        /** Tổng điểm từ mọi nhiệm vụ đã hoàn thành từ trước tới nay. */
        private int total;
        private int today;
        private int todayMax;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Mission {
        private String code;
        private String title;
        private String description;
        private int points;
        private double progress;
        private double target;

        /** Đơn vị của progress/target: "bữa", "kcal", "g", "lần". */
        private String unit;
        private boolean completed;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Achievement {
        private String code;
        private String title;
        private String description;
        private int progress;
        private int target;
        private boolean unlocked;
    }

    @Getter
    @Setter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Insight {
        /** POSITIVE | WARNING | INFO — client chọn màu/icon. */
        private String tone;
        private String message;

        /** Câu hỏi gợi ý để mở đầu cuộc trò chuyện với AI Coach. */
        private String coachPrompt;
    }
}
