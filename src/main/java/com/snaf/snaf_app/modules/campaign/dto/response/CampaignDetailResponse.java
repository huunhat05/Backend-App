package com.snaf.snaf_app.modules.campaign.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chi tiết chiến dịch. create/update trả cùng cấu trúc (from/to = tháng này, số liệu theo khoảng đó).
 *
 * clicks = lượt bấm được đếm (không bot, dedupe 30 phút); uniqueVisitors = visitor_hash khác nhau trong đó.
 * proBuyers = account thuộc chiến dịch có ≥1 đơn PAID trong kỳ; revenue = tổng amount các đơn đó (VND).
 * platforms luôn đủ 7 nền tảng theo thứ tự enum; daily chỉ gồm ngày (lịch VN) có click.
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CampaignDetailResponse {

    private UUID id;
    private String slug;
    private String name;
    private String destinationUrl;
    private String note;
    private boolean archived;
    private LocalDateTime createdAt;
    private LocalDate from;
    private LocalDate to;

    private Totals totals;
    private List<PlatformItem> platforms;
    private List<DailyItem> daily;

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class Totals {
        private long clicks;
        private long uniqueVisitors;
        private long botClicks;
        private long signups;
        private long verifiedSignups;
        /** Account cũ được gán chiến dịch lúc đăng nhập trong kỳ (không tính vào signups). */
        private long returningUsers;
        private long proBuyers;
        private long revenue;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PlatformItem {
        private String platform;
        private String code;
        private String url;
        private long clicks;
        private long uniqueVisitors;
        private long signups;
        private long returningUsers;
        private long proBuyers;
        private long revenue;
        /** ANDROID / IOS / DESKTOP / OTHER → số lượt bấm được đếm. */
        private Map<String, Long> devices;
        private long inAppClicks;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DailyItem {
        private LocalDate date;
        /** Đủ 7 nền tảng → số lượt bấm được đếm trong ngày. */
        private Map<String, Long> byPlatform;
    }
}
