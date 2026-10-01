package com.snaf.snaf_app.modules.nutrition.services.impl;

import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.modules.aiusage.dto.AiUsageRecordCommand;
import com.snaf.snaf_app.modules.aiusage.enums.AiUsageFeature;
import com.snaf.snaf_app.modules.aiusage.enums.AiUsageStatus;
import com.snaf.snaf_app.modules.aiusage.services.AiUsageRecordService;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionSuggestionResponse;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.services.MealService;
import com.snaf.snaf_app.modules.nutrition.services.NutritionSuggestionService;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiCallResult;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiClient;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiJsonParsingUtils;
import com.snaf.snaf_app.shared.infrastructure.ai.GeminiOptions;
import com.snaf.snaf_app.shared.infrastructure.ai.VietnameseFoodReferenceTable;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.RedisSupported;
import com.snaf.snaf_app.shared.infrastructure.caches.keys.RedisKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.snaf.snaf_app.shared.infrastructure.ai.GeminiJsonParsingUtils.clampMacro;
import static com.snaf.snaf_app.shared.infrastructure.ai.GeminiJsonParsingUtils.quantity;
import static com.snaf.snaf_app.shared.infrastructure.ai.GeminiJsonParsingUtils.trimTo;
import static com.snaf.snaf_app.shared.infrastructure.ai.GeminiTextUtils.sha256Hex;
import static com.snaf.snaf_app.shared.infrastructure.ai.GeminiTextUtils.stripCodeFence;

/**
 * Gợi ý món còn thiếu (GET /nutrition/suggestions) — xem contract mục 2. Cache Redis DÙNG CHUNG
 * giữa mọi user (không theo accountId) — 2 user có cùng goal/mealType/remaining (đã bucket) thì
 * nhận cùng gợi ý, tiết kiệm lượt gọi Gemini.
 */
@Slf4j
@Service
public class NutritionSuggestionServiceImpl implements NutritionSuggestionService {

    private static final int LOW_REMAINING_THRESHOLD = 100;
    private static final int CALORIE_BUCKET = 50;
    private static final int GRAM_BUCKET = 5;
    private static final int MAX_SUMMARY_LENGTH = 200;
    private static final int MAX_REASON_LENGTH = 120;
    private static final int SEED = 7;

    private static final String SYSTEM_PROMPT = """
            Bạn là chuyên gia dinh dưỡng gợi ý món ăn giúp người dùng bổ sung phần dinh dưỡng còn
            thiếu trong ngày. Chỉ trả về MỘT đối tượng JSON đúng cấu trúc sau, không thêm chữ nào khác:
            {"summary": string, "items": [
              {"name": string, "quantity": number, "unit": string,
               "calories": number, "proteinG": number, "fatG": number, "carbsG": number, "reason": string}
            ]}
            Quy tắc:
            - Gợi ý 1-3 món ĂN VIỆT NAM phổ biến, phù hợp bữa ăn được yêu cầu, giúp bổ sung phần
              dinh dưỡng CÒN THIẾU (remaining) mà KHÔNG vượt quá remaining.calories quá nhiều
              (tổng calo các món gợi ý nên nằm trong khoảng 70%-110% remaining.calories).
            - Ưu tiên món có trong BẢNG CHUẨN dưới đây (dùng đúng tên/khẩu phần/số liệu của bảng);
              món không có trong bảng thì ước lượng hợp lý theo món gần giống.
            - "reason": đúng 1 câu ngắn (tối đa 120 ký tự) giải thích tại sao món này phù hợp
              (vd nhiều đạm, ít dầu mỡ, hợp bữa tối nhẹ...).
            - "summary": đúng 1 câu ngắn (tối đa 160 ký tự) tổng kết còn thiếu gì, nên ưu tiên loại món nào.
            - quantity/unit là khẩu phần đề xuất (vd 1 "dĩa", 1 "tô", 1 "ly").
            - calories/proteinG/fatG/carbsG là giá trị cho TOÀN BỘ khẩu phần đề xuất, làm tròn
              calories tới bội số 10, protein/fat/carbs tới số nguyên.

            BẢNG CHUẨN (tên | khẩu phần hệ số 1 | kcal | protein/fat/carbs gram):
            """ + VietnameseFoodReferenceTable.TABLE;

    private static final String PROMPT_HASH = sha256Hex(SYSTEM_PROMPT.getBytes(StandardCharsets.UTF_8));

    private final MealService mealService;
    private final ProfileService profileService;
    private final GeminiClient geminiClient;
    private final AiDailyQuota aiDailyQuota;
    private final AiUsageRecordService aiUsageRecordService;
    private final RedisSupported cacheRedis;
    private final ObjectMapper objectMapper;
    private final EntitlementService entitlementService;

    public NutritionSuggestionServiceImpl(MealService mealService,
                                           ProfileService profileService,
                                           GeminiClient geminiClient,
                                           AiDailyQuota aiDailyQuota,
                                           AiUsageRecordService aiUsageRecordService,
                                           @Qualifier("cacheRedis") RedisSupported cacheRedis,
                                           ObjectMapper objectMapper,
                                           EntitlementService entitlementService) {
        this.mealService = mealService;
        this.profileService = profileService;
        this.geminiClient = geminiClient;
        this.aiDailyQuota = aiDailyQuota;
        this.aiUsageRecordService = aiUsageRecordService;
        this.cacheRedis = cacheRedis;
        this.objectMapper = objectMapper;
        this.entitlementService = entitlementService;
    }

    @Override
    public NutritionSuggestionResponse getSuggestions(UUID accountId, String rawDate, MealType mealType, boolean refresh) {
        LocalDate date = DateUtils.parseAndValidate(rawDate);
        NutritionDayResponse day = mealService.getDay(accountId, rawDate);
        TargetsResponse targets = day.getTargets();
        if (targets == null) {
            throw new ApiException(ErrorCode.PROFILE_INCOMPLETE);
        }
        MealType type = mealType != null ? mealType : MealType.inferFromVnNow();
        TargetsResponse remaining = computeRemaining(targets, day.getTotals());

        String dailyKey = RedisKeys.aiSuggestionDailyKey(accountId.toString(), DateUtils.today().toString());
        long dailyLimit = entitlementService.limits(accountId).suggestionDaily();

        if (remaining.getCalories() != null && remaining.getCalories() < LOW_REMAINING_THRESHOLD) {
            return NutritionSuggestionResponse.builder()
                    .date(date)
                    .mealType(type)
                    .remaining(remaining)
                    .summary("Bạn đã gần đủ năng lượng hôm nay, không cần bổ sung thêm.")
                    .suggestions(List.of())
                    .remainingToday((int) aiDailyQuota.remaining(dailyKey, dailyLimit))
                    .cached(false)
                    .build();
        }

        Goal goal = resolveGoal(accountId);
        String cacheKey = buildCacheKey(goal, type, remaining);

        NutritionSuggestionResponse.Item[] cachedItems = null;
        String cachedSummary = null;
        boolean cached = false;
        if (!refresh) {
            CachedPayload payload = readCache(cacheKey);
            if (payload != null) {
                cached = true;
                cachedSummary = payload.summary();
                cachedItems = payload.items().toArray(new NutritionSuggestionResponse.Item[0]);
            }
        }

        List<NutritionSuggestionResponse.Item> items;
        String summary;
        if (cached) {
            items = List.of(cachedItems);
            summary = cachedSummary;
        } else {
            aiDailyQuota.checkAndIncrement(dailyKey, dailyLimit, ErrorCode.AI_SUGGESTION_LIMIT_EXCEEDED);
            CachedPayload parsed;
            try {
                GeminiCallResult callResult = callGemini(type, goal, remaining);
                if (callResult.failure() != null) {
                    recordUsage(accountId, callResult, AiUsageStatus.FAILED);
                    throw new ApiException(callResult.failure());
                }
                try {
                    parsed = parse(callResult.text());
                } catch (ApiException ex) {
                    recordUsage(accountId, callResult, AiUsageStatus.FAILED);
                    throw ex;
                }
                recordUsage(accountId, callResult, AiUsageStatus.SUCCESS);
            } catch (RuntimeException ex) {
                // Gemini/parse lỗi → hoàn lại lượt đã trừ.
                aiDailyQuota.release(dailyKey);
                throw ex;
            }
            writeCache(cacheKey, parsed);
            items = parsed.items();
            summary = parsed.summary();
        }

        return NutritionSuggestionResponse.builder()
                .date(date)
                .mealType(type)
                .remaining(remaining)
                .summary(summary)
                .suggestions(items)
                .remainingToday((int) aiDailyQuota.remaining(dailyKey, dailyLimit))
                .cached(cached)
                .build();
    }

    private Goal resolveGoal(UUID accountId) {
        try {
            var profile = profileService.getProfile(accountId);
            return profile != null ? profile.getGoal() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /** targets − totals cả ngày, kẹp ≥ 0 (xem contract). */
    private static TargetsResponse computeRemaining(TargetsResponse targets, MacroTotals totals) {
        return TargetsResponse.builder()
                .calories(clampInt(nz(targets.getCalories()) - nz(totals != null ? totals.getCalories() : null)))
                .proteinG(clampInt(nz(targets.getProteinG()) - nz(totals != null ? totals.getProteinG() : null)))
                .fatG(clampInt(nz(targets.getFatG()) - nz(totals != null ? totals.getFatG() : null)))
                .carbsG(clampInt(nz(targets.getCarbsG()) - nz(totals != null ? totals.getCarbsG() : null)))
                .build();
    }

    private static int clampInt(double v) {
        return (int) Math.max(0, Math.round(v));
    }

    private static double nz(Double v) {
        return v != null ? v : 0.0;
    }

    private static double nz(Integer v) {
        return v != null ? v : 0.0;
    }

    /** Bucket remaining để cache dùng chung được giữa các user gần giống nhau (xem contract). */
    static TargetsResponse bucket(TargetsResponse remaining) {
        return TargetsResponse.builder()
                .calories(roundToBucket(remaining.getCalories(), CALORIE_BUCKET))
                .proteinG(roundToBucket(remaining.getProteinG(), GRAM_BUCKET))
                .fatG(roundToBucket(remaining.getFatG(), GRAM_BUCKET))
                .carbsG(roundToBucket(remaining.getCarbsG(), GRAM_BUCKET))
                .build();
    }

    private static Integer roundToBucket(Integer v, int bucket) {
        if (v == null) {
            return 0;
        }
        return Math.round(v / (float) bucket) * bucket;
    }

    private String buildCacheKey(Goal goal, MealType mealType, TargetsResponse remaining) {
        TargetsResponse bucketed = bucket(remaining);
        String raw = geminiClient.model() + "|" + PROMPT_HASH + "|" + goal + "|" + mealType + "|"
                + bucketed.getCalories() + "," + bucketed.getProteinG() + "," + bucketed.getFatG() + "," + bucketed.getCarbsG();
        return RedisKeys.aiSuggestionResultKey(sha256Hex(raw));
    }

    private GeminiCallResult callGemini(MealType mealType, Goal goal, TargetsResponse remaining) {
        String userText = "Bữa ăn: " + mealType + "\nMục tiêu: " + (goal != null ? goal : Goal.MAINTAIN)
                + "\nPhần dinh dưỡng còn thiếu trong ngày (remaining): calories=" + remaining.getCalories()
                + ", proteinG=" + remaining.getProteinG() + ", fatG=" + remaining.getFatG()
                + ", carbsG=" + remaining.getCarbsG();
        Content content = Content.fromParts(Part.fromText(userText));
        return geminiClient.generate(SYSTEM_PROMPT, List.of(content), GeminiOptions.jsonDeterministic(SEED));
    }

    private void recordUsage(UUID accountId, GeminiCallResult callResult, AiUsageStatus status) {
        aiUsageRecordService.record(AiUsageRecordCommand.builder()
                .accountId(accountId)
                .feature(AiUsageFeature.MEAL_SUGGESTION)
                .model(geminiClient.model())
                .status(status)
                .promptTokens(callResult.promptTokens())
                .cachedTokens(callResult.cachedTokens())
                .outputTokens(callResult.outputTokens())
                .thinkingTokens(callResult.thinkingTokens())
                .totalTokens(callResult.totalTokens())
                .latencyMs(callResult.latencyMs())
                .hasNote(false)
                .build());
    }

    private CachedPayload parse(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(rawJson));
            String summary = trimTo(root.path("summary").asString(null), MAX_SUMMARY_LENGTH);

            List<NutritionSuggestionResponse.Item> items = new ArrayList<>();
            if (root.path("items").isArray()) {
                for (JsonNode n : root.path("items")) {
                    String name = trimTo(n.path("name").asString(null), 150);
                    if (name == null || items.size() >= 3) {
                        continue;
                    }
                    items.add(NutritionSuggestionResponse.Item.builder()
                            .name(name)
                            .quantity(quantity(n.path("quantity")))
                            .unit(trimTo(n.path("unit").asString(null), 20))
                            .calories(clampMacro(n.path("calories"), 5000))
                            .proteinG(clampMacro(n.path("proteinG"), 1000))
                            .fatG(clampMacro(n.path("fatG"), 1000))
                            .carbsG(clampMacro(n.path("carbsG"), 1000))
                            .reason(trimTo(n.path("reason").asString(null), MAX_REASON_LENGTH))
                            .build());
                }
            }
            return new CachedPayload(summary, items);
        } catch (Exception ex) {
            log.error("Không parse được JSON gợi ý món từ Gemini: {}", ex.toString());
            throw new ApiException(ErrorCode.AI_ANALYSIS_FAILED);
        }
    }

    private CachedPayload readCache(String key) {
        try {
            String json = cacheRedis.get(key);
            return json == null ? null : objectMapper.readValue(json, CachedPayload.class);
        } catch (Exception ex) {
            log.warn("Đọc cache gợi ý món thất bại: {}", ex.toString());
            return null;
        }
    }

    private void writeCache(String key, CachedPayload payload) {
        try {
            cacheRedis.set(key, objectMapper.writeValueAsString(payload), RedisKeys.TTL_AI_SUGGESTION_RESULT);
        } catch (Exception ex) {
            log.warn("Ghi cache gợi ý món thất bại: {}", ex.toString());
        }
    }

    /** Phần được cache DÙNG CHUNG giữa mọi user — chỉ summary + items (không phụ thuộc user). */
    record CachedPayload(String summary, List<NutritionSuggestionResponse.Item> items) {
    }
}
