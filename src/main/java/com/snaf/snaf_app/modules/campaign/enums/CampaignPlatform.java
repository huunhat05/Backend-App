package com.snaf.snaf_app.modules.campaign.enums;

import lombok.Getter;

import java.util.Locale;
import java.util.Optional;

/** Nền tảng phát link chiến dịch. Mỗi chiến dịch có đúng 1 link / nền tảng, theo thứ tự khai báo. */
@Getter
public enum CampaignPlatform {

    FACEBOOK("Facebook", "fb"),
    TIKTOK("TikTok", "tt"),
    INSTAGRAM("Instagram", "ig"),
    ZALO("Zalo", "zl"),
    YOUTUBE("YouTube", "yt"),
    GOOGLE("Google", "gg"),
    OTHER("Khác", "kh");

    private final String label;
    private final String shortCode;

    CampaignPlatform(String label, String shortCode) {
        this.label = label;
        this.shortCode = shortCode;
    }

    /** Giá trị utm_source: tên viết thường (facebook, tiktok, ...). */
    public String utmValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Khớp utm_source (không phân biệt hoa thường, đã trim) với nền tảng; không khớp → empty. */
    public static Optional<CampaignPlatform> fromUtm(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String v = raw.trim().toLowerCase(Locale.ROOT);
        for (CampaignPlatform p : values()) {
            if (p.utmValue().equals(v)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }
}
