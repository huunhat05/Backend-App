package com.snaf.snaf_app.modules.nutrition.services.impl;

import com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig.PlanLimits;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.modules.aiusage.services.AiUsageRecordService;
import com.snaf.snaf_app.modules.nutrition.dto.response.FoodAnalysisResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.modules.aiusage.dto.AiUsageRecordCommand;
import com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.ai.ClaudeClient;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiCallResult;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiClient;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiOptions;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.InMemoryRedisSupportedFactory;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.storage.ImageStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho GeminiFoodAnalysisService — tập trung vào field MỚI (flags/comment/mealType/
 * score, xem contract mục 1.1). Không gọi Gemini thật: GeminiClient bị mock.
 */
@ExtendWith(MockitoExtension.class)
class GeminiFoodAnalysisServiceTest {

    @Mock private ImageStorageService imageStorageService;
    @Mock private AiUsageRecordService aiUsageRecordService;
    @Mock private GeminiClient geminiClient;
    @Mock private ClaudeClient claudeClient;
    @Mock private ProfileService profileService;
    @Mock private EntitlementService entitlementService;

    private RedisSupported cacheRedis;
    private AiDailyQuota aiDailyQuota;
    private GeminiFoodAnalysisService service;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3, 4, 5};

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        cacheRedis = InMemoryRedisSupportedFactory.create();
        RedisSupported dailyRedis = InMemoryRedisSupportedFactory.create();
        aiDailyQuota = new AiDailyQuota(dailyRedis);

        service = new GeminiFoodAnalysisService(objectMapper, cacheRedis, imageStorageService,
                aiUsageRecordService, geminiClient, claudeClient, aiDailyQuota, profileService, entitlementService);
        lenient().when(entitlementService.limits(any())).thenReturn(new PlanLimits(30, 20, 20, 0, 0));
        ReflectionTestUtils.setField(service, "maxImageBytes", 8_388_608L);

        when(geminiClient.model()).thenReturn("gemini-3.8-flash");
    }

    private MockMultipartFile image() {
        return new MockMultipartFile("image", "food.jpg", "image/jpeg", JPEG_BYTES);
    }

    @Test
    void parsesFlagsAndCommentAndDropsUnknownFlags() {
        String json = """
                {"food": true, "description": "Phở bò",
                 "items": [{"name": "Phở bò", "quantity": 1, "unit": "tô", "calories": 450, "proteinG": 25, "fatG": 12, "carbsG": 60}],
                 "flags": ["LEAN_PROTEIN", "VEGETABLES", "NOT_A_REAL_FLAG", "FRIED"],
                 "comment": "Phở thơm ngon, thêm rau sống nữa là tròn vị!"}
                """;
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 100, 0, 50, 0, 150, 500, null));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null); // hồ sơ chưa hoàn thiện -> score null

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH);

        assertThat(result.isFood()).isTrue();
        assertThat(result.getFlags()).containsExactlyInAnyOrder("LEAN_PROTEIN", "VEGETABLES", "FRIED");
        assertThat(result.getFlags()).doesNotContain("NOT_A_REAL_FLAG");
        assertThat(result.getComment()).isEqualTo("Phở thơm ngon, thêm rau sống nữa là tròn vị!");
        assertThat(result.getMealType()).isEqualTo(MealType.LUNCH);
        assertThat(result.getScore()).isNull(); // targets null -> score null
    }

    @Test
    void commentLongerThan120CharsIsTrimmed() {
        String longComment = "a".repeat(200);
        String json = """
                {"food": true, "description": "d",
                 "items": [{"name": "Cơm trắng", "quantity": 1, "unit": "chén", "calories": 200, "proteinG": 4, "fatG": 0, "carbsG": 45}],
                 "flags": [], "comment": "%s"}
                """.formatted(longComment);
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 10, 0, 10, 0, 20, 100, null));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, MealType.SNACK);

        assertThat(result.getComment()).hasSize(120);
    }

    @Test
    void computesScoreWhenTargetsAvailable() {
        String json = """
                {"food": true, "description": "d",
                 "items": [{"name": "Ức gà nướng", "quantity": 1, "unit": "miếng", "calories": 240, "proteinG": 45, "fatG": 6, "carbsG": 0}],
                 "flags": ["LEAN_PROTEIN"], "comment": "Món giàu đạm!"}
                """;
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 10, 0, 10, 0, 20, 100, null));

        TargetsResponse targets = TargetsResponse.builder().calories(2000).proteinG(120).fatG(56).carbsG(220).build();
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(targets);
        ProfileResponse profile = ProfileResponse.builder().goal(Goal.MAINTAIN).targets(targets).build();
        when(profileService.getProfile(ACCOUNT_ID)).thenReturn(profile);

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH);

        assertThat(result.getScore()).isNotNull();
        assertThat(result.getScore().getBreakdown()).hasSize(4);
        assertThat(result.getScore().getValue()).isBetween(0, 100);
    }

    @Test
    void foodFalseHasNullScoreAndFlagsCommentEmpty() {
        String json = """
                {"food": false, "description": "Không phải đồ ăn", "items": []}
                """;
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 10, 0, 10, 0, 20, 100, null));

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, null);

        assertThat(result.isFood()).isFalse();
        assertThat(result.getScore()).isNull();
        assertThat(result.getMealType()).isNotNull(); // suy từ giờ VN hiện tại
    }

    @Test
    void inferredMealTypeWhenParamMissing() {
        String json = """
                {"food": true, "description": "d",
                 "items": [{"name": "Táo", "quantity": 1, "unit": "quả", "calories": 95, "proteinG": 0, "fatG": 0, "carbsG": 25}],
                 "flags": ["FRUIT"], "comment": "OK"}
                """;
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 10, 0, 10, 0, 20, 100, null));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, null);

        assertThat(result.getMealType()).isEqualTo(MealType.inferFromVnNow());
    }

    @Test
    void unknownFlagsFullyDroppedResultsInEmptyList() {
        String json = """
                {"food": true, "description": "d",
                 "items": [{"name": "A", "quantity": 1, "unit": "phần", "calories": 100, "proteinG": 5, "fatG": 2, "carbsG": 10}],
                 "flags": ["MADE_UP_1", "MADE_UP_2"], "comment": "c"}
                """;
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(json, 10, 0, 10, 0, 20, 100, null));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, MealType.DINNER);

        assertThat(result.getFlags()).isEmpty();
    }

    // ── Claude dự phòng khi Gemini lỗi ───────────────────────────────────────

    private static final GeminiCallResult GEMINI_FAILED =
            new GeminiCallResult(null, 0, 0, 0, 0, 0, 20_000, ErrorCode.AI_ANALYSIS_FAILED);

    private static final String PHO_JSON = """
            {"food": true, "description": "Phở bò",
             "items": [{"name": "Phở bò", "quantity": 1, "unit": "tô", "calories": 450, "proteinG": 25, "fatG": 12, "carbsG": 60}],
             "flags": [], "comment": "c"}
            """;

    @Test
    void fallsBackToClaudeWhenGeminiFailsAndLogsBothModels() {
        when(claudeClient.isAvailable()).thenReturn(true);
        when(claudeClient.model()).thenReturn("claude-haiku-5-5");
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class))).thenReturn(GEMINI_FAILED);
        when(claudeClient.generateFromImage(anyString(), any(), anyString(), anyString()))
                .thenReturn(new GeminiCallResult(PHO_JSON, 5000, 0, 400, 0, 5400, 3000, null));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

        FoodAnalysisResponse result = service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH);

        assertThat(result.isFood()).isTrue();
        assertThat(result.getItems()).hasSize(1);

        // Claude là lớp cuối: chuỗi Gemini/DeepSeek trong GeminiClient chạy đủ trước (không ép 1 lần).
        ArgumentCaptor<GeminiOptions> options = ArgumentCaptor.forClass(GeminiOptions.class);
        verify(geminiClient).generate(any(), anyList(), options.capture());
        assertThat(options.getValue().maxAttempts()).isNull();

        ArgumentCaptor<AiUsageRecordCommand> usage = ArgumentCaptor.forClass(AiUsageRecordCommand.class);
        verify(aiUsageRecordService, times(2)).record(usage.capture());
        assertThat(usage.getAllValues().get(0).model()).isEqualTo("gemini-3.8-flash");
        assertThat(usage.getAllValues().get(0).status()).isEqualTo(AiUsageStatus.FAILED);
        assertThat(usage.getAllValues().get(1).model()).isEqualTo("claude-haiku-5-5");
        assertThat(usage.getAllValues().get(1).status()).isEqualTo(AiUsageStatus.SUCCESS);
    }

    @Test
    void throwsWhenGeminiAndClaudeBothFail() {
        when(claudeClient.isAvailable()).thenReturn(true);
        when(claudeClient.model()).thenReturn("claude-haiku-5-5");
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class))).thenReturn(GEMINI_FAILED);
        when(claudeClient.generateFromImage(anyString(), any(), anyString(), anyString()))
                .thenReturn(new GeminiCallResult(null, 0, 0, 0, 0, 0, 20_000, ErrorCode.AI_ANALYSIS_FAILED));

        assertThatThrownBy(() -> service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH))
                .isInstanceOf(ApiException.class);
        verify(aiUsageRecordService, times(2)).record(any());
    }

    @Test
    void noFallbackWhenClaudeUnavailable() {
        when(claudeClient.isAvailable()).thenReturn(false);
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class))).thenReturn(GEMINI_FAILED);

        assertThatThrownBy(() -> service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH))
                .isInstanceOf(ApiException.class);

        ArgumentCaptor<GeminiOptions> options = ArgumentCaptor.forClass(GeminiOptions.class);
        verify(geminiClient).generate(any(), anyList(), options.capture());
        assertThat(options.getValue().maxAttempts()).isNull(); // theo app.gemini.max-attempts
        verify(claudeClient, never()).generateFromImage(any(), any(), any(), any());
    }

    @Test
    void doesNotCacheResultFromGeminiFallbackModel() {
        when(geminiClient.generate(any(), anyList(), any(GeminiOptions.class)))
                .thenReturn(new GeminiCallResult(PHO_JSON, 100, 0, 50, 0, 150, 500, null, "gemini-3.7-flash"));
        when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

        service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH);
        service.analyze(ACCOUNT_ID, image(), null, MealType.LUNCH);

        // Cùng ảnh nhưng lần 1 do model dự phòng trả lời → không cache, lần 2 gọi lại model.
        verify(geminiClient, times(2)).generate(any(), anyList(), any(GeminiOptions.class));
        ArgumentCaptor<AiUsageRecordCommand> usage = ArgumentCaptor.forClass(AiUsageRecordCommand.class);
        verify(aiUsageRecordService, times(2)).record(usage.capture());
        assertThat(usage.getAllValues()).allSatisfy(u -> assertThat(u.model()).isEqualTo("gemini-3.7-flash"));
    }
}
