package com.snaf.snaf_app.modules.campaign.util;

/** IP client: hop đầu của X-Forwarded-For (sau reverse proxy), không có thì dùng remote address. */
public final class ClientIpResolver {

    private ClientIpResolver() {
    }

    public static String resolve(String forwardedFor, String remoteAddr) {
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            String first = forwardedFor.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return remoteAddr == null ? "" : remoteAddr;
    }
}
