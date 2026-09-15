package com.snaf.snaf_app.shared.infrastructure.security;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;

/**
 * Verify Google ID token (Sign in with Google) bằng GoogleIdTokenVerifier chính chủ.
 * Verifier được build 1 lần (singleton, thread-safe) thay vì mỗi request — tránh
 * tạo lại NetHttpTransport/GsonFactory tốn kém không cần thiết.
 */
@Slf4j
@Component
public class GoogleTokenService {

    // Web application OAuth client ID — audience của ID token. PHẢI set qua .env (GOOGLE_CLIENT_ID).
    @Value("${app.google.client-id:}")
    private String clientId;

    private GoogleIdTokenVerifier verifier;

    @PostConstruct
    void init() {
        // Không throw ở đây dù client-id rỗng: cho phép app start bình thường khi
        // tính năng Google login chưa được cấu hình, chỉ fail khi có request thật gọi tới.
        if (!StringUtils.hasText(clientId)) {
            log.warn("app.google.client-id chưa được cấu hình — /api/v1/auth/google sẽ báo lỗi khi được gọi");
            return;
        }

        List<String> audience = Collections.singletonList(clientId);
        this.verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(audience)
                // Mặc định GoogleIdTokenVerifier đã chấp nhận cả 2 issuer này, khai báo
                // tường minh để rõ ràng và chống thay đổi mặc định ở version sau.
                .setIssuers(List.of("accounts.google.com", "https://accounts.google.com"))
                .build();
    }

    /**
     * Verify Google ID token (chữ ký, audience, issuer, hạn dùng) và trả về payload.
     * Token sai/giả mạo/hết hạn/sai audience, hoặc app.google.client-id chưa cấu hình
     * → ApiException(GOOGLE_TOKEN_INVALID).
     */
    public GoogleIdToken.Payload verify(String idToken) {
        if (verifier == null) {
            log.error("Google login được gọi nhưng app.google.client-id chưa được cấu hình");
            throw new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID);
        }

        GoogleIdToken token;
        try {
            token = verifier.verify(idToken);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.warn("Lỗi khi verify Google ID token: {}", ex.getMessage());
            throw new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID);
        } catch (java.io.IOException ex) {
            // Lỗi mạng khi verifier tải Google public certs — không phải lỗi client
            log.error("Lỗi I/O khi verify Google ID token: {}", ex.getMessage());
            throw new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID);
        }

        if (token == null) {
            throw new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID);
        }

        GoogleIdToken.Payload payload = token.getPayload();
        validateEmailVerified(payload);

        return payload;
    }

    /**
     * Bắt buộc email_verified == true.
     * KHÔNG dùng payload.getEmailVerified() (cast thẳng sang Boolean): claim "email_verified"
     * lưu nội bộ dưới dạng Object nên nếu Google/Gson trả về nó dưới dạng String ("true"/"false")
     * thay vì boolean JSON thật, cast sẽ ném ClassCastException không được catch ở verify()
     * → lọt xuống GlobalExceptionHandler thành lỗi 500 thay vì 401. Đọc raw value và tự
     * kiểm tra kiểu để luôn trả đúng GOOGLE_TOKEN_INVALID, không bao giờ 500.
     * Package-private (không private) để unit test gọi thẳng, không cần dựng payload
     * thật từ GoogleIdTokenVerifier (vốn cần verify chữ ký/mạng, không hợp cho unit test).
     */
    void validateEmailVerified(GoogleIdToken.Payload payload) {
        Object rawEmailVerified = payload.get("email_verified");
        boolean emailVerified = switch (rawEmailVerified) {
            case Boolean b -> b;
            case String s -> Boolean.parseBoolean(s);
            case null, default -> false;
        };

        if (!emailVerified) {
            throw new ApiException(ErrorCode.GOOGLE_TOKEN_INVALID, "Email Google chưa được xác thực");
        }
    }
}
