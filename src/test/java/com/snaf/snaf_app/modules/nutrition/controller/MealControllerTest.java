package com.snaf.snaf_app.modules.nutrition.controller;

import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.services.MealService;
import com.snaf.snaf_app.modules.nutrition.services.MealIdempotencyService;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.security.JwtAuthenticationFilter;
import com.snaf.snaf_app.shared.infrastructure.security.MaintenanceFilter;
import com.snaf.snaf_app.shared.infrastructure.security.RestAccessDeniedHandler;
import com.snaf.snaf_app.shared.infrastructure.security.RestAuthenticationEntryPoint;
import com.snaf.snaf_app.shared.infrastructure.security.SecurityConfig;
import com.snaf.snaf_app.shared.infrastructure.security.SecurityErrorResponseWriter;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MockMvc slice test cho MealController (B2 — nhật ký bữa ăn). MealService bị mock (tầng
 * service đã test riêng trong MealServiceImplTest).
 *
 * Mọi endpoint /nutrition, /meals đều yêu cầu đăng nhập (@AuthenticationPrincipal UUID —
 * SecurityConfig.PUBLIC_ENDPOINTS không liệt kê) nên — GIỐNG ProfileControllerTest, KHÁC
 * AuthControllerTest — test này GIỮ filter chain thật (không @AutoConfigureMockMvc(addFilters =
 * false)) bằng @Import(SecurityConfig.class) + các bean xử lý lỗi 401/403 thật
 * (RestAuthenticationEntryPoint/RestAccessDeniedHandler/SecurityErrorResponseWriter).
 * JwtAuthenticationFilter/MaintenanceFilter (cần bean JwtService/FlagsmithService... không có
 * trong slice test) bị mock thành pass-through (chỉ gọi tiếp filter chain, không set
 * Authentication) — accountId cho các test "đã đăng nhập" được set thủ công qua authenticated()
 * (SecurityMockMvcRequestPostProcessors.authentication), tương đương JwtAuthenticationFilter thật
 * set principal = UUID accountId.
 *
 * Trước đây file này dùng @AutoConfigureMockMvc(addFilters = false): tắt filter chain khiến
 * @AuthenticationPrincipal UUID không resolve đúng (SecurityContext do
 * SecurityMockMvcRequestPostProcessors.authentication(...) thiết lập cần
 * SecurityContextHolderFilter trong chain để nạp vào request), nên accountId thực nhận vào
 * controller không khớp eq(ACCOUNT_ID) trong các stub — mọi lời gọi mealService rơi vào default
 * unstubbed (null/no-op) dù test đã when(...)/doThrow(...) đúng. Chuyển sang giữ filter chain
 * thật (như ProfileControllerTest) khắc phục việc này.
 *
 * Test methods giữ FLAT (không @Nested) — dùng tiền tố tên (getDay_*, addMealItems_*, ...) làm
 * cơ chế nhóm, với tên nhóm cũ giữ lại dưới dạng comment từng section.
 */
@WebMvcTest(controllers = MealController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
        SecurityErrorResponseWriter.class})
class MealControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MealService mealService;

    @MockitoBean
    private MealIdempotencyService mealIdempotencyService;

    @MockitoBean
    private EntitlementService entitlementService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private MaintenanceFilter maintenanceFilter;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @BeforeEach
    void passThroughSecurityFilters() throws Exception {
        doAnswer(inv -> {
            FilterChain chain = inv.getArgument(2);
            chain.doFilter(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
        doAnswer(inv -> {
            FilterChain chain = inv.getArgument(2);
            chain.doFilter(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(maintenanceFilter).doFilter(any(), any(), any());
    }

    private RequestPostProcessor authenticated() {
        return SecurityMockMvcRequestPostProcessors.authentication(
                new UsernamePasswordAuthenticationToken(ACCOUNT_ID, null, List.of()));
    }

    private MacroTotals totals(double cal, double protein, double fat, double carbs) {
        return MacroTotals.builder().calories(cal).proteinG(protein).fatG(fat).carbsG(carbs).build();
    }

    private MealResponse emptySlot(MealType type) {
        return MealResponse.builder()
                .id(null).mealType(type).date(java.time.LocalDate.of(2026, 9, 15))
                .eatenTime(null).note(null).imageUrl(null).source(MealSource.MANUAL)
                .totals(totals(0, 0, 0, 0)).items(List.of())
                .build();
    }

    private String validAddMealItemsBody() {
        return """
                {
                  "date": "2026-09-15",
                  "mealType": "LUNCH",
                  "eatenTime": "12:15",
                  "items": [
                    { "name": "Cơm tấm", "quantity": 1, "unit": "đĩa",
                      "calories": 600, "proteinG": 30, "fatG": 20, "carbsG": 75 }
                  ]
                }
                """;
    }

    private String validItemBody() {
        return """
                { "name": "Phở bò", "quantity": 1, "unit": "tô",
                  "calories": 450, "proteinG": 25, "fatG": 12, "carbsG": 60 }
                """;
    }

    // ── GET /api/v1/nutrition ─────────────────────────────────────────────

    @Test
    @DisplayName("GET /nutrition: valid date -> 200 with ApiResponse envelope {code,message,result,timestamp}")
    void getDay_success_returns200WithEnvelope() throws Exception {
        NutritionDayResponse response = NutritionDayResponse.builder()
                .date(java.time.LocalDate.of(2026, 9, 15))
                .totals(totals(0, 0, 0, 0))
                .targets(null)
                .weightKg(null)
                .meals(List.of(emptySlot(MealType.BREAKFAST), emptySlot(MealType.LUNCH),
                        emptySlot(MealType.DINNER), emptySlot(MealType.SNACK)))
                .build();
        when(mealService.getDay(eq(ACCOUNT_ID), eq("2026-09-15"))).thenReturn(response);

        mockMvc.perform(get("/api/v1/nutrition").param("date", "2026-09-15").with(authenticated()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("success"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.result.date").value("2026-09-15"))
                .andExpect(jsonPath("$.result.meals.length()").value(4))
                .andExpect(jsonPath("$.result.meals[0].mealType").value("BREAKFAST"))
                .andExpect(jsonPath("$.result.meals[1].mealType").value("LUNCH"))
                .andExpect(jsonPath("$.result.meals[2].mealType").value("DINNER"))
                .andExpect(jsonPath("$.result.meals[3].mealType").value("SNACK"));
    }

    @Test
    @DisplayName("GET /nutrition: service throws INVALID_DATE (malformed/out-of-range date) -> 400 invalid_date")
    void getDay_serviceThrowsInvalidDate_returns400() throws Exception {
        when(mealService.getDay(eq(ACCOUNT_ID), anyString())).thenThrow(new ApiException(ErrorCode.INVALID_DATE));

        mockMvc.perform(get("/api/v1/nutrition").param("date", "not-a-date").with(authenticated()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_date"));
    }

    @Test
    @DisplayName("GET /nutrition: service ném PRO_REQUIRED (Free xem ngày quá historyDays) -> 403 pro_required")
    void getDay_freePlanBeyondHistory_returns403ProRequired() throws Exception {
        when(mealService.getDay(eq(ACCOUNT_ID), anyString()))
                .thenThrow(new ApiException(ErrorCode.PRO_REQUIRED, "Gói Free chỉ xem được 30 ngày gần nhất."));

        mockMvc.perform(get("/api/v1/nutrition").param("date", "2026-01-01").with(authenticated()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("pro_required"));
    }

    @Test
    @DisplayName("GET /nutrition: missing required `date` query param falls through to the generic 500 handler " +
            "(no MissingServletRequestParameterException handler is registered) -- impl-vs-contract discrepancy, see report")
    void getDay_missingDateParam_returns500NotBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition").with(authenticated()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("internal_server_error"));
    }

    // ── POST /api/v1/meals ──────────────────────────────────────────────

    @Test
    @DisplayName("POST /meals: valid body -> 200 with the created/updated meal")
    void addMealItems_success_returns200() throws Exception {
        MealResponse response = MealResponse.builder()
                .id(UUID.randomUUID()).mealType(MealType.LUNCH).date(java.time.LocalDate.of(2026, 9, 15))
                .eatenTime(java.time.LocalTime.of(12, 15)).source(MealSource.MANUAL)
                .totals(totals(600, 30, 20, 75)).items(List.of())
                .build();
        when(mealService.addMealItems(eq(ACCOUNT_ID), any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAddMealItemsBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("success"))
                .andExpect(jsonPath("$.result.mealType").value("LUNCH"));
    }

    @Test
    @DisplayName("POST /meals: empty items list -> 400 validation_error")
    void addMealItems_emptyItems_returns400() throws Exception {
        String body = """
                { "date": "2026-09-15", "mealType": "LUNCH", "items": [] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.items").exists());
    }

    @Test
    @DisplayName("POST /meals: more than 20 items -> 400 validation_error")
    void addMealItems_tooManyItems_returns400() throws Exception {
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < 21; i++) {
            if (i > 0) items.append(",");
            items.append("""
                    { "name": "Item", "calories": 10, "proteinG": 1, "fatG": 1, "carbsG": 1 }
                    """);
        }
        String body = "{ \"date\": \"2026-09-15\", \"mealType\": \"LUNCH\", \"items\": [" + items + "] }";

        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.items").exists());
    }

    @Test
    @DisplayName("POST /meals: item missing name -> 400 validation_error on items[0].name")
    void addMealItems_missingItemName_returns400() throws Exception {
        String body = """
                { "date": "2026-09-15", "mealType": "LUNCH",
                  "items": [ { "calories": 100, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result['items[0].name']").exists());
    }

    @Test
    @DisplayName("POST /meals: negative calories -> 400 validation_error on items[0].calories")
    void addMealItems_negativeCalories_returns400() throws Exception {
        String body = """
                { "date": "2026-09-15", "mealType": "LUNCH",
                  "items": [ { "name": "X", "calories": -1, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result['items[0].calories']").exists());
    }

    @Test
    @DisplayName("POST /meals: quantity of exactly 0 -> 400 validation_error (must be strictly > 0)")
    void addMealItems_zeroQuantity_returns400() throws Exception {
        String body = """
                { "date": "2026-09-15", "mealType": "LUNCH",
                  "items": [ { "name": "X", "quantity": 0, "calories": 1, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result['items[0].quantity']").exists());
    }

    @Test
    @DisplayName("POST /meals: missing mealType -> 400 validation_error")
    void addMealItems_missingMealType_returns400() throws Exception {
        String body = """
                { "date": "2026-09-15",
                  "items": [ { "name": "X", "calories": 1, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.mealType").exists());
    }

    @Test
    @DisplayName("POST /meals: missing date -> 400 validation_error")
    void addMealItems_missingDate_returns400() throws Exception {
        String body = """
                { "mealType": "LUNCH",
                  "items": [ { "name": "X", "calories": 1, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;
        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.date").exists());
    }

    @Test
    @DisplayName("POST /meals: service throws INVALID_DATE (out-of-range date) -> 400 invalid_date")
    void addMealItems_serviceThrowsInvalidDate_returns400() throws Exception {
        when(mealService.addMealItems(eq(ACCOUNT_ID), any())).thenThrow(new ApiException(ErrorCode.INVALID_DATE));

        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAddMealItemsBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_date"));
    }

    @Test
    @DisplayName("POST /meals: malformed `date` string in the JSON body -> 400 invalid_format, NOT invalid_date " +
            "(AddMealItemsRequest.date is bound as LocalDate by Jackson at HTTP binding time -- " +
            "unlike GET /nutrition's raw-String date parsed via DateUtils) -- impl-vs-contract " +
            "discrepancy: same logical error ('invalid date') maps to two different error codes " +
            "depending on the endpoint, see report")
    void addMealItems_malformedDateInBody_returns400InvalidFormatNotInvalidDate() throws Exception {
        String body = """
                { "date": "not-a-date", "mealType": "LUNCH",
                  "items": [ { "name": "X", "calories": 1, "proteinG": 1, "fatG": 1, "carbsG": 1 } ] }
                """;

        mockMvc.perform(post("/api/v1/meals").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_format"));
    }

    // ── PATCH /api/v1/meals/{mealId} ────────────────────────────────────

    @Test
    @DisplayName("PATCH /meals/{id}: valid body -> 200 with the updated meal")
    void patchMeal_success_returns200() throws Exception {
        UUID mealId = UUID.randomUUID();
        MealResponse response = MealResponse.builder()
                .id(mealId).mealType(MealType.BREAKFAST).date(java.time.LocalDate.of(2026, 9, 15))
                .eatenTime(java.time.LocalTime.of(7, 45)).source(MealSource.MANUAL)
                .totals(totals(0, 0, 0, 0)).items(List.of())
                .build();
        when(mealService.patchMeal(eq(ACCOUNT_ID), eq(mealId), any())).thenReturn(response);

        mockMvc.perform(patch("/api/v1/meals/" + mealId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eatenTime\":\"07:45\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.eatenTime").value("07:45:00"));
    }

    @Test
    @DisplayName("PATCH /meals/{id}: meal not found -> 404 meal_not_found")
    void patchMeal_notFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        when(mealService.patchMeal(eq(ACCOUNT_ID), eq(mealId), any()))
                .thenThrow(new ApiException(ErrorCode.MEAL_NOT_FOUND));

        mockMvc.perform(patch("/api/v1/meals/" + mealId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"x\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_not_found"));
    }

    @Test
    @DisplayName("PATCH /meals/{id}: non-UUID path variable -> 400 (MethodArgumentTypeMismatchException handler)")
    void patchMeal_invalidUuidPath_returns400() throws Exception {
        mockMvc.perform(patch("/api/v1/meals/not-a-uuid").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    // ── PUT /api/v1/meals/{mealId}/items/{itemId} ───────────────────────

    @Test
    @DisplayName("PUT /meals/{id}/items/{id}: valid body -> 200 with the updated meal")
    void updateItem_success_returns200() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        MealResponse response = MealResponse.builder()
                .id(mealId).mealType(MealType.LUNCH).date(java.time.LocalDate.of(2026, 9, 15))
                .source(MealSource.MANUAL).totals(totals(450, 25, 12, 60)).items(List.of())
                .build();
        when(mealService.updateItem(eq(ACCOUNT_ID), eq(mealId), eq(itemId), any())).thenReturn(response);

        mockMvc.perform(put("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validItemBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.mealType").value("LUNCH"));
    }

    @Test
    @DisplayName("PUT /meals/{id}/items/{id}: missing name -> 400 validation_error")
    void updateItem_missingName_returns400() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        String body = """
                { "calories": 100, "proteinG": 1, "fatG": 1, "carbsG": 1 }
                """;
        mockMvc.perform(put("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"))
                .andExpect(jsonPath("$.result.name").exists());
    }

    @Test
    @DisplayName("PUT /meals/{id}/items/{id}: meal not found -> 404 meal_not_found")
    void updateItem_mealNotFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(mealService.updateItem(eq(ACCOUNT_ID), eq(mealId), eq(itemId), any()))
                .thenThrow(new ApiException(ErrorCode.MEAL_NOT_FOUND));

        mockMvc.perform(put("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validItemBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_not_found"));
    }

    @Test
    @DisplayName("PUT /meals/{id}/items/{id}: item not found in meal -> 404 meal_item_not_found")
    void updateItem_itemNotFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(mealService.updateItem(eq(ACCOUNT_ID), eq(mealId), eq(itemId), any()))
                .thenThrow(new ApiException(ErrorCode.MEAL_ITEM_NOT_FOUND));

        mockMvc.perform(put("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validItemBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_item_not_found"));
    }

    @Test
    @DisplayName("PUT /meals/{id}/items/{id}: non-UUID itemId path variable -> 400 (MethodArgumentTypeMismatchException handler)")
    void updateItem_invalidUuidPath_returns400() throws Exception {
        UUID mealId = UUID.randomUUID();
        mockMvc.perform(put("/api/v1/meals/" + mealId + "/items/not-a-uuid").with(authenticated())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validItemBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    // ── DELETE /api/v1/meals/{mealId}/items/{itemId} ────────────────────

    @Test
    @DisplayName("DELETE /meals/{id}/items/{id}: valid ids -> 200 with the resulting meal (or empty slot)")
    void deleteItem_success_returns200() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        MealResponse response = emptySlot(MealType.SNACK);
        when(mealService.deleteItem(ACCOUNT_ID, mealId, itemId)).thenReturn(response);

        mockMvc.perform(delete("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.id").doesNotExist())
                .andExpect(jsonPath("$.result.mealType").value("SNACK"));
    }

    @Test
    @DisplayName("DELETE /meals/{id}/items/{id}: meal not found -> 404 meal_not_found")
    void deleteItem_mealNotFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(mealService.deleteItem(ACCOUNT_ID, mealId, itemId)).thenThrow(new ApiException(ErrorCode.MEAL_NOT_FOUND));

        mockMvc.perform(delete("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_not_found"));
    }

    @Test
    @DisplayName("DELETE /meals/{id}/items/{id}: item not found in meal -> 404 meal_item_not_found")
    void deleteItem_itemNotFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(mealService.deleteItem(ACCOUNT_ID, mealId, itemId)).thenThrow(new ApiException(ErrorCode.MEAL_ITEM_NOT_FOUND));

        mockMvc.perform(delete("/api/v1/meals/" + mealId + "/items/" + itemId).with(authenticated()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_item_not_found"));
    }

    // ── DELETE /api/v1/meals/{mealId} ───────────────────────────────────

    @Test
    @DisplayName("DELETE /meals/{id}: meal found -> 200 with null result")
    void deleteMeal_success_returns200WithNullResult() throws Exception {
        UUID mealId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/meals/" + mealId).with(authenticated()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("success"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    @Test
    @DisplayName("DELETE /meals/{id}: meal not found -> 404 meal_not_found")
    void deleteMeal_notFound_returns404() throws Exception {
        UUID mealId = UUID.randomUUID();
        doThrow(new ApiException(ErrorCode.MEAL_NOT_FOUND)).when(mealService).deleteMeal(ACCOUNT_ID, mealId);

        mockMvc.perform(delete("/api/v1/meals/" + mealId).with(authenticated()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("meal_not_found"));
    }

    // ── Authentication requirement ───────────────────────────────────────
    // Filter chain thật (xem javadoc đầu file) nên request không có Authentication bị
    // RestAuthenticationEntryPoint chặn 401 unauthenticated trước khi tới controller/service.

    @Test
    @DisplayName("GET /nutrition: chưa đăng nhập -> 401 unauthenticated")
    void getDay_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition").param("date", "2026-09-15"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthenticated"));
    }

    @Test
    @DisplayName("GET /meals/frequent: trả envelope + mảng món, limit mặc định 6")
    void getFrequent_returnsEnvelopeWithDefaultLimit() throws Exception {
        when(mealService.getFrequentFoods(ACCOUNT_ID, 6)).thenReturn(List.of(
                com.snaf.snaf_app.modules.nutrition.dto.response.FrequentFoodResponse.builder()
                        .name("Phở bò").quantity(1.0).unit("tô").calories(450.0).proteinG(25.0)
                        .carbsG(55.0).fatG(12.0).count(9).lastUsedAt(java.time.LocalDate.of(2026, 9, 15))
                        .build()));

        mockMvc.perform(get("/api/v1/meals/frequent").with(authenticated()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("success"))
                .andExpect(jsonPath("$.result[0].name").value("Phở bò"))
                .andExpect(jsonPath("$.result[0].count").value(9))
                .andExpect(jsonPath("$.result[0].lastUsedAt").value("2026-09-15"))
                .andExpect(jsonPath("$.result[0].carbsG").value(55.0))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("GET /meals/frequent?limit=3: chuyển limit xuống service (service kẹp 1..12)")
    void getFrequent_passesLimit() throws Exception {
        when(mealService.getFrequentFoods(ACCOUNT_ID, 3)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/meals/frequent").param("limit", "3").with(authenticated()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").isEmpty());
        verify(mealService).getFrequentFoods(ACCOUNT_ID, 3);
    }

    @Test
    @DisplayName("GET /meals/frequent: chưa đăng nhập -> 401 unauthenticated")
    void getFrequent_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/meals/frequent"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthenticated"));
    }

    @Test
    @DisplayName("POST /meals: chưa đăng nhập -> 401 unauthenticated")
    void addMealItems_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/meals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAddMealItemsBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthenticated"));
    }
}
