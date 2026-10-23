package com.snaf.snaf_app.modules.campaign.util;

import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignRedirectUrlsTest {

    private static final UUID CLICK = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void build_plainDestination_appendsTrackingParams() {
        String url = CampaignRedirectUrls.build("https://snaf-home.pages.dev/", CampaignPlatform.FACEBOOK, "tet-sale", CLICK);
        assertThat(url).isEqualTo("https://snaf-home.pages.dev/?utm_source=facebook&utm_medium=social"
                + "&utm_campaign=tet-sale&sc=11111111-2222-3333-4444-555555555555");
    }

    @Test
    void build_preservesExistingQueryAndFragment() {
        String url = CampaignRedirectUrls.build("https://snaf.app/p?ref=abc%20d&x=1#pricing",
                CampaignPlatform.TIKTOK, "promo", CLICK);
        assertThat(url).startsWith("https://snaf.app/p?ref=abc%20d&x=1&utm_source=tiktok&utm_medium=social&utm_campaign=promo&sc=");
        assertThat(url).endsWith("#pricing");
    }

    @Test
    void build_replacesStaleTrackingParamsInDestination() {
        String url = CampaignRedirectUrls.build("https://snaf.app/?utm_source=old&keep=1&sc=zzz",
                CampaignPlatform.ZALO, "promo", CLICK);
        assertThat(url).contains("keep=1").contains("utm_source=zalo").doesNotContain("utm_source=old").doesNotContain("sc=zzz");
        assertThat(url.split("utm_source=", -1)).hasSize(2);
    }

    @Test
    void build_encodesParamValues() {
        // slug hợp lệ không cần encode, nhưng giá trị lạ phải được encode, không phá cấu trúc query
        String url = CampaignRedirectUrls.build("https://snaf.app/", CampaignPlatform.OTHER, "a&b=c d", CLICK);
        assertThat(url).contains("utm_campaign=a%26b%3Dc+d").contains("utm_source=other");
    }
}
