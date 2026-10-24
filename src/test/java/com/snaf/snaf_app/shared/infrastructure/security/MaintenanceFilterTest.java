package com.snaf.snaf_app.shared.infrastructure.security;

import com.snaf.snaf_app.shared.infrastructure.flagsmith.MaintenanceState;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Unit test MaintenanceFilter — các miễn trừ khi bảo trì BẬT (admin, GET checkout, auth) và các path vẫn bị chặn. */
@ExtendWith(MockitoExtension.class)
class MaintenanceFilterTest {

    @Mock private MaintenanceState maintenanceState;

    private void maintenance(boolean active, boolean allowLogin, String message) {
        lenient().when(maintenanceState.current())
                .thenReturn(new MaintenanceState.Snapshot(active, allowLogin, message));
    }

    private MockHttpServletResponse run(String method, String uri, FilterChain chain) throws Exception {
        MaintenanceFilter filter = new MaintenanceFilter(maintenanceState, JsonMapper.builder().build());
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest(method, uri), response, chain);
        return response;
    }

    private void assertPassed(String method, String uri) throws Exception {
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = run(method, uri, chain);
        verify(chain).doFilter(any(), any());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private String assertBlocked(String method, String uri) throws Exception {
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = run(method, uri, chain);
        verifyNoInteractions(chain);
        assertThat(response.getStatus()).isEqualTo(503);
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("\"maintenance\"");
        return body;
    }

    @Test
    @DisplayName("Bảo trì BẬT: /api/v1/admin/** cho qua")
    void adminPath_passesDuringMaintenance() throws Exception {
        maintenance(true, false, "Đang bảo trì");
        assertPassed("GET", "/api/v1/admin/users");
        assertPassed("POST", "/api/v1/admin/users/123/lock");
    }

    @Test
    @DisplayName("Bảo trì BẬT: GET /billing/checkout/{id} cho qua, POST/DELETE vẫn bị chặn")
    void checkoutStatus_getPasses_otherMethodsBlocked() throws Exception {
        maintenance(true, false, "Đang bảo trì");
        assertPassed("GET", "/api/v1/billing/checkout/abc-123");
        assertBlocked("POST", "/api/v1/billing/checkout");
        assertBlocked("POST", "/api/v1/billing/checkout/abc-123");
        assertBlocked("DELETE", "/api/v1/billing/checkout/abc-123");
    }

    @Test
    @DisplayName("Bảo trì BẬT: login/refresh/me/logout cho qua filter, google/register... vẫn bị chặn")
    void authPaths_passthroughOnlyForExactList() throws Exception {
        maintenance(true, false, null);
        assertPassed("POST", "/api/v1/auth/login");
        assertPassed("POST", "/api/v1/auth/refresh");
        assertPassed("GET", "/api/v1/auth/me");
        assertPassed("POST", "/api/v1/auth/logout");
        assertBlocked("POST", "/api/v1/auth/google");
        assertBlocked("POST", "/api/v1/auth/register");
        assertBlocked("POST", "/api/v1/auth/forgot-password");
    }

    @Test
    @DisplayName("Bảo trì BẬT: path thường bị chặn 503 với message Flagsmith, mặc định khi thiếu")
    void normalPath_blockedWithMessage() throws Exception {
        maintenance(true, false, "Bảo trì đến 5h");
        assertThat(assertBlocked("GET", "/api/v1/meals")).contains("Bảo trì đến 5h");

        maintenance(true, false, null);
        assertThat(assertBlocked("GET", "/api/v1/meals")).contains("Hệ thống đang bảo trì");
    }

    @Test
    @DisplayName("Bảo trì TẮT: path thường không bị ảnh hưởng")
    void normalPath_passesWhenMaintenanceOff() throws Exception {
        maintenance(false, false, null);
        assertPassed("GET", "/api/v1/meals");
        assertPassed("POST", "/api/v1/billing/checkout");
    }
}
