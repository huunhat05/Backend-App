package com.snaf.snaf_app.modules.campaign.util;

import com.snaf.snaf_app.modules.campaign.enums.DeviceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class UserAgentParserTest {

    private static final String ANDROID_CHROME =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";
    private static final String IPHONE_SAFARI =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1";
    private static final String WINDOWS_CHROME =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    @ParameterizedTest
    @ValueSource(strings = {
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)",
            "Facebot",
            "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
            "Mozilla/5.0 (compatible; bingbot/2.0)",
            "TelegramBot (like TwitterBot)",
            "Twitterbot/1.0",
            "Slackbot-LinkExpanding 1.0",
            "WhatsApp/2.23.20.0 A",
            "Mozilla/5.0 (compatible; Discordbot/2.0)",
            "LinkedInBot/1.0",
            "Zalo link preview bot",
            "Mozilla/5.0 (compatible; SomeCrawler/1.0)",
            "Mozilla/5.0 (compatible; Spider/1.0)",
            "Generic Link Preview Fetcher"
    })
    void parse_knownBots_areBots(String ua) {
        assertThat(UserAgentParser.parse(ua).bot()).isTrue();
    }

    @Test
    void parse_blankOrNullUserAgent_isBot() {
        assertThat(UserAgentParser.parse(null).bot()).isTrue();
        assertThat(UserAgentParser.parse("  ").bot()).isTrue();
    }

    @Test
    void parse_realBrowsers_areNotBots() {
        assertThat(UserAgentParser.parse(ANDROID_CHROME).bot()).isFalse();
        assertThat(UserAgentParser.parse(IPHONE_SAFARI).bot()).isFalse();
        assertThat(UserAgentParser.parse(WINDOWS_CHROME).bot()).isFalse();
    }

    @Test
    void parse_detectsDevice() {
        assertThat(UserAgentParser.parse(ANDROID_CHROME).device()).isEqualTo(DeviceType.ANDROID);
        assertThat(UserAgentParser.parse(IPHONE_SAFARI).device()).isEqualTo(DeviceType.IOS);
        assertThat(UserAgentParser.parse("Mozilla/5.0 (iPad; CPU OS 17_4 like Mac OS X)").device()).isEqualTo(DeviceType.IOS);
        assertThat(UserAgentParser.parse(WINDOWS_CHROME).device()).isEqualTo(DeviceType.DESKTOP);
        assertThat(UserAgentParser.parse("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)").device()).isEqualTo(DeviceType.DESKTOP);
        assertThat(UserAgentParser.parse("Mozilla/5.0 (X11; Linux x86_64)").device()).isEqualTo(DeviceType.DESKTOP);
        assertThat(UserAgentParser.parse("SomeSmartTV/1.0").device()).isEqualTo(DeviceType.OTHER);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36 [FB_IAB/FB4A;FBAV/450.0.0.38.108;]",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile/21A329 [FBAN/FBIOS;FBAV/450.0;]",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile/21A329 Instagram 320.0.0",
            "Mozilla/5.0 (Linux; Android 13) Chrome/120 Mobile Safari/537.36 Zalo/12.0",
            "Mozilla/5.0 (Linux; Android 13) Chrome/120 Mobile Safari/537.36 TikTok 32.0",
            "Mozilla/5.0 (Linux; Android 13) Chrome/120 musical_ly_32.0",
            "Mozilla/5.0 (iPhone) Mobile BytedanceWebview/d8a21c6",
            "Mozilla/5.0 (Linux; Android 13) Chrome/120 Mobile Safari/537.36 Line/13.0.0"
    })
    void parse_inAppBrowsers_areDetected(String ua) {
        UserAgentParser.Info info = UserAgentParser.parse(ua);
        assertThat(info.inApp()).isTrue();
        assertThat(info.bot()).isFalse();
    }

    @Test
    void parse_plainBrowser_isNotInApp() {
        assertThat(UserAgentParser.parse(ANDROID_CHROME).inApp()).isFalse();
        assertThat(UserAgentParser.parse(WINDOWS_CHROME).inApp()).isFalse();
    }

    @Test
    void clientIp_usesFirstForwardedHop_elseRemoteAddr() {
        assertThat(ClientIpResolver.resolve("1.2.3.4, 10.0.0.1", "127.0.0.1")).isEqualTo("1.2.3.4");
        assertThat(ClientIpResolver.resolve("  5.6.7.8 ", "127.0.0.1")).isEqualTo("5.6.7.8");
        assertThat(ClientIpResolver.resolve(null, "127.0.0.1")).isEqualTo("127.0.0.1");
        assertThat(ClientIpResolver.resolve(" ", "127.0.0.1")).isEqualTo("127.0.0.1");
    }
}
