package com.snaf.snaf_app.modules.campaign.util;

import com.snaf.snaf_app.modules.campaign.enums.CampaignPlatform;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Dựng URL đích của redirect: giữ nguyên query/fragment của destination, thêm utm_* + sc. */
public final class CampaignRedirectUrls {

    private static final Set<String> TRACKING_KEYS = Set.of("utm_source", "utm_medium", "utm_campaign", "sc");

    private CampaignRedirectUrls() {
    }

    public static String build(String destinationUrl, CampaignPlatform platform, String slug, UUID clickId) {
        String url = destinationUrl;
        String fragment = "";
        int hash = url.indexOf('#');
        if (hash >= 0) {
            fragment = url.substring(hash);
            url = url.substring(0, hash);
        }

        String base = url;
        String query = "";
        int q = url.indexOf('?');
        if (q >= 0) {
            base = url.substring(0, q);
            query = url.substring(q + 1);
        }

        // Query cũ giữ nguyên (không decode/encode lại), chỉ bỏ các key tracking cũ để không bị trùng.
        List<String> parts = new ArrayList<>();
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            String key = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
            if (!TRACKING_KEYS.contains(key)) {
                parts.add(pair);
            }
        }
        parts.add("utm_source=" + enc(platform.utmValue()));
        parts.add("utm_medium=social");
        parts.add("utm_campaign=" + enc(slug));
        parts.add("sc=" + enc(clickId.toString()));

        return base + "?" + String.join("&", parts) + fragment;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
