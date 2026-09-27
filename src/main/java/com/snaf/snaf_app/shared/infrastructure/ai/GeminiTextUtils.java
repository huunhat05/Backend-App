package com.snaf.snaf_app.shared.infrastructure.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Tiện ích text dùng chung cho các service gọi Gemini (phân tích ảnh, gợi ý món, AI Coach). */
public final class GeminiTextUtils {

    private GeminiTextUtils() {
    }

    /** Gemini đôi khi bọc JSON trong ```json ... ``` dù đã ép responseMimeType — bóc ra nếu có. */
    public static String stripCodeFence(String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            int lastFence = t.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return t.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return t;
    }

    public static String sha256Hex(byte[]... chunks) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (byte[] c : chunks) {
                md.update(c);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String sha256Hex(String s) {
        return sha256Hex(s.getBytes(StandardCharsets.UTF_8));
    }
}
