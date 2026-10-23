package com.snaf.snaf_app.modules.campaign.util;

import java.time.Duration;
import java.time.LocalDateTime;

/** Quy tắc đếm lượt bấm: bot không đếm; cùng visitor bấm lại cùng link trong 30 phút không đếm. */
public final class CampaignClickPolicy {

    public static final Duration DEDUPE_WINDOW = Duration.ofMinutes(30);

    private CampaignClickPolicy() {
    }

    /**
     * @param lastCountedAt lần bấm ĐƯỢC ĐẾM gần nhất của cùng visitor + cùng link (null nếu chưa có)
     */
    public static boolean isCounted(boolean bot, LocalDateTime lastCountedAt, LocalDateTime now) {
        if (bot) {
            return false;
        }
        // Đủ 30 phút trở lên kể từ lần đếm trước thì đếm lại.
        return lastCountedAt == null || !lastCountedAt.isAfter(now.minus(DEDUPE_WINDOW));
    }
}
