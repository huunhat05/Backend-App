package com.snaf.snaf_app.shared.infrastructure.security;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test nằm CÙNG package với GoogleTokenService để gọi thẳng các method
 * package-private (init(), validateEmailVerified()) — verify() thật đòi hỏi
 * gọi mạng/kiểm tra chữ ký JWT (GoogleIdTokenVerifier), không hợp cho unit test,
 * nên 2 nhánh dễ vỡ nhất (client-id rỗng, email_verified sai kiểu/false) được
 * test tách biệt khỏi phần đó.
 */
class GoogleTokenServiceTest {

    // client-id rỗng (chưa cấu hình app.google.client-id) → verify() phải luôn báo
    // GOOGLE_TOKEN_INVALID (401), KHÔNG được để app crash lúc verify token thật.
    @Test
    void verify_blankClientId_throwsGoogleTokenInvalid() throws Exception {
        GoogleTokenService service = new GoogleTokenService();
        setClientId(service, "");
        service.init();

        assertThatThrownBy(() -> service.verify("any-token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_TOKEN_INVALID);
    }

    // Field clientId chưa từng được set (giống lúc bean chưa được Spring @Value inject) cũng phải an toàn.
    @Test
    void verify_clientIdNeverConfigured_throwsGoogleTokenInvalid() throws Exception {
        GoogleTokenService service = new GoogleTokenService();
        service.init();

        assertThatThrownBy(() -> service.verify("any-token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_TOKEN_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "False", "no", ""})
    void validateEmailVerified_notVerified_throwsGoogleTokenInvalid(String rawValue) {
        GoogleTokenService service = new GoogleTokenService();
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.set("email_verified", rawValue);

        assertThatThrownBy(() -> service.validateEmailVerified(payload))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_TOKEN_INVALID);
    }

    @Test
    void validateEmailVerified_missingClaim_throwsGoogleTokenInvalid() {
        GoogleTokenService service = new GoogleTokenService();
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();

        assertThatThrownBy(() -> service.validateEmailVerified(payload))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOOGLE_TOKEN_INVALID);
    }

    // Trường hợp bình thường: Google trả JSON boolean true → Gson parse thành java.lang.Boolean
    @Test
    void validateEmailVerified_booleanTrue_doesNotThrow() {
        GoogleTokenService service = new GoogleTokenService();
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setEmailVerified(true);

        assertThatCode(() -> service.validateEmailVerified(payload)).doesNotThrowAnyException();
    }

    // Phòng trường hợp claim tới dưới dạng String "true" (không đúng chuẩn OIDC nhưng không được crash 500)
    @Test
    void validateEmailVerified_stringTrue_doesNotThrow() {
        GoogleTokenService service = new GoogleTokenService();
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.set("email_verified", "true");

        assertThatCode(() -> service.validateEmailVerified(payload)).doesNotThrowAnyException();
    }

    private static void setClientId(GoogleTokenService service, String value) throws Exception {
        Field field = GoogleTokenService.class.getDeclaredField("clientId");
        field.setAccessible(true);
        field.set(service, value);
    }
}
