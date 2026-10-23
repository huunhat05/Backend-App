package com.snaf.snaf_app.modules.campaign.util;

import com.snaf.snaf_app.shared.common.util.DateUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HexFormat;

/**
 * visitor_hash = HMAC-SHA256(secret, IP | User-Agent | ngày VN) dạng hex — không lưu IP thô, và muối theo
 * ngày khiến không thể theo dõi một người qua nhiều ngày. Secret lấy từ app.campaign.visitor-hash-secret;
 * để trống thì dẫn xuất từ JWT secret (HMAC(jwtSecret, "campaign-visitor-hash")), không hard-code gì.
 */
@Component
public class VisitorHasher {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final byte[] key;

    public VisitorHasher(@Value("${app.campaign.visitor-hash-secret:}") String configuredSecret,
                         @Value("${app.jwt.secret}") String jwtSecret) {
        this.key = deriveKey(configuredSecret, jwtSecret);
    }

    public String hash(String ip, String userAgent) {
        return hash(ip, userAgent, DateUtils.today());
    }

    public String hash(String ip, String userAgent, LocalDate day) {
        String data = nullToEmpty(ip) + "|" + nullToEmpty(userAgent) + "|" + day;
        return HexFormat.of().formatHex(hmac(key, data));
    }

    static byte[] deriveKey(String configuredSecret, String jwtSecret) {
        if (configuredSecret != null && !configuredSecret.isBlank()) {
            return configuredSecret.getBytes(StandardCharsets.UTF_8);
        }
        return hmac(nullToEmpty(jwtSecret).getBytes(StandardCharsets.UTF_8), "campaign-visitor-hash");
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key.length == 0 ? new byte[]{0} : key, HMAC_ALGORITHM));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Không tính được HMAC-SHA256", ex);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
