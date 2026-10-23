package com.snaf.snaf_app.modules.campaign.util;

import com.snaf.snaf_app.modules.campaign.enums.DeviceType;

import java.util.regex.Pattern;

/** Phân tích User-Agent của lượt bấm link: bot, thiết bị, trình duyệt nhúng trong app (in-app browser). */
public final class UserAgentParser {

    public record Info(boolean bot, DeviceType device, boolean inApp) {
    }

    /** Bot/crawler/link-preview: tên cụ thể (theo contract) + chữ chung bot|crawler|spider|preview. */
    private static final Pattern BOT = Pattern.compile(
            "facebookexternalhit|facebot|telegrambot|twitterbot|slackbot|whatsapp|discordbot|linkedinbot"
                    + "|googlebot|bingbot|bot|crawler|spider|preview",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern IN_APP = Pattern.compile(
            "FBAN|FBAV|Instagram|Zalo|TikTok|musical_ly|BytedanceWebview|\\bLine/",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern IOS = Pattern.compile("iPhone|iPad|iPod", Pattern.CASE_INSENSITIVE);
    private static final Pattern DESKTOP = Pattern.compile("Windows NT|Macintosh|X11|CrOS|Linux", Pattern.CASE_INSENSITIVE);

    private UserAgentParser() {
    }

    public static Info parse(String userAgent) {
        // UA rỗng gần như chắc chắn là script/bot, không phải người dùng trình duyệt thật.
        if (userAgent == null || userAgent.isBlank()) {
            return new Info(true, DeviceType.OTHER, false);
        }
        return new Info(isBot(userAgent), detectDevice(userAgent), IN_APP.matcher(userAgent).find());
    }

    public static boolean isBot(String userAgent) {
        return userAgent == null || userAgent.isBlank() || BOT.matcher(userAgent).find();
    }

    public static DeviceType detectDevice(String userAgent) {
        if (userAgent == null) {
            return DeviceType.OTHER;
        }
        // Android phải xét trước vì UA Android chứa cả "Linux".
        if (userAgent.toLowerCase().contains("android")) {
            return DeviceType.ANDROID;
        }
        if (IOS.matcher(userAgent).find()) {
            return DeviceType.IOS;
        }
        if (DESKTOP.matcher(userAgent).find()) {
            return DeviceType.DESKTOP;
        }
        return DeviceType.OTHER;
    }
}
