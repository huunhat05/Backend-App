package com.snaf.snaf_app.modules.campaign.controller;

import com.snaf.snaf_app.modules.campaign.services.CampaignRedirectService;
import com.snaf.snaf_app.modules.campaign.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Link theo dõi chiến dịch — PUBLIC (không cần đăng nhập, xem SecurityConfig.PUBLIC_ENDPOINTS).
 * Link phát hành dạng ngắn /l/{code}; /api/v1/l/{code} giữ lại cho link đã dán trước đó.
 * Luôn 302 + no-store: code lạ cũng về landing, không bao giờ 4xx/5xx.
 */
@RestController
@RequestMapping({"/l", "/api/v1/l"})
@RequiredArgsConstructor
public class CampaignRedirectController {

    private final CampaignRedirectService redirectService;

    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code, HttpServletRequest request) {
        String ip = ClientIpResolver.resolve(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        // HEAD (bot/health check dò link) trả cùng redirect nhưng không ghi click.
        boolean record = !"HEAD".equalsIgnoreCase(request.getMethod());
        String location = redirectService.resolveRedirect(code, ip, request.getHeader(HttpHeaders.USER_AGENT), record);

        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, location)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .build();
    }
}
