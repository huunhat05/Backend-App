package com.snaf.snaf_app.modules.nutrition.services.impl;

import tools.jackson.databind.JsonNode;
import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealItemRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealScoreRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.FrequentFoodResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealItemResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionMonthResponse;
import com.snaf.snaf_app.modules.nutrition.entity.Meal;
import com.snaf.snaf_app.modules.nutrition.entity.MealItem;
import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.repository.MealRepository;
import com.snaf.snaf_app.modules.nutrition.services.MealService;
import com.snaf.snaf_app.modules.profile.dto.response.ProfileResponse;
import com.snaf.snaf_app.modules.profile.entity.WeightLog;
import com.snaf.snaf_app.modules.profile.repository.WeightLogRepository;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.modules.subscription.services.EntitlementService;
import com.snaf.snaf_app.shared.common.dto.MacroTotals;
import com.snaf.snaf_app.shared.common.dto.MealScore;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.FoodFlag;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.nutrition.MealScoreCalculator;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import com.snaf.snaf_app.shared.infrastructure.storage.ImageStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * B2 — nhật ký bữa ăn. Meal là aggregate root của MealItem: mọi thao tác item đi qua Meal
 * (tìm/sửa/xóa item đều load Meal trước — xem contract "404-on-foreign-ownership": meal
 * không thuộc account → meal_not_found; item không thuộc meal đó (dù item id có tồn tại ở
 * meal khác) → item_not_found, KHÔNG lộ việc item đó tồn tại ở đâu).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MealServiceImpl implements MealService {

    private final MealRepository mealRepository;
    private final WeightLogRepository weightLogRepository;
    private final ProfileService profileService;
    private final ImageStorageService imageStorageService;
    private final EntitlementService entitlementService;

    @Override
    @Transactional(readOnly = true)
    public NutritionDayResponse getDay(UUID accountId, String rawDate) {
        LocalDate date = DateUtils.parseAndValidate(rawDate);
        // Gói Free chỉ xem được historyDays ngày gần nhất → 403 pro_required.
        entitlementService.assertHistoryAccess(accountId, date);

        // 1 query duy nhất (JOIN FETCH items qua @EntityGraph) — tránh N+1 khi build 4 slot.
        List<Meal> meals = mealRepository.findByAccountIdAndMealDate(accountId, date);
        Map<MealType, Meal> byType = new EnumMap<>(MealType.class);
        meals.forEach(meal -> byType.put(meal.getMealType(), meal));

        ScoringContext scoring = loadScoring(accountId);

        MacroTotals dayTotals = MacroTotals.zero();
        List<MealResponse> mealResponses = new java.util.ArrayList<>();
        for (MealType type : MealType.values()) { // thứ tự khai báo enum = BREAKFAST, LUNCH, DINNER, SNACK
            Meal meal = byType.get(type);
            MealResponse mealResponse = (meal != null) ? toMealResponse(meal, scoring) : emptySlot(date, type);
            mealResponses.add(mealResponse);
            dayTotals = dayTotals.plus(mealResponse.getTotals());
        }

        Double weightKg = weightLogRepository.findByAccountIdAndLogDate(accountId, date)
                .map(WeightLog::getWeightKg)
                .orElse(null);

        return NutritionDayResponse.builder()
                .date(date)
                .totals(dayTotals)
                .targets(scoring.targets())
                .weightKg(weightKg)
                .meals(mealResponses)
                .build();
    }

    /** Cửa sổ "món hay ăn" (ngày, lịch VN) và ngưỡng tối thiểu để coi là thói quen. */
    static final int FREQUENT_WINDOW_DAYS = 60;
    static final int FREQUENT_MIN_COUNT = 2;
    static final int FREQUENT_MAX_LIMIT = 12;

    /**
     * GET /meals/frequent — 1 query lấy các món trong cửa sổ (mới nhất trước), gộp theo tên chuẩn
     * hóa ở đây: dòng gặp ĐẦU TIÊN của mỗi nhóm = lần ghi gần nhất → lấy khẩu phần/macro/tên gốc.
     * Cửa sổ bị cắt theo historyDays của gói Free (cùng quy tắc với /nutrition/month).
     */
    @Override
    @Transactional(readOnly = true)
    public List<FrequentFoodResponse> getFrequentFoods(UUID accountId, int limit) {
        int size = Math.max(1, Math.min(FREQUENT_MAX_LIMIT, limit));
        int windowDays = FREQUENT_WINDOW_DAYS;
        int historyDays = entitlementService.limits(accountId).historyDays();
        if (historyDays > 0) {
            windowDays = Math.min(windowDays, historyDays);
        }
        LocalDate today = DateUtils.today();
        LocalDate from = today.minusDays(windowDays - 1L);

        Map<String, FrequentFoodResponse> groups = new LinkedHashMap<>();
        for (MealRepository.FoodRow row : mealRepository.findFoodRows(accountId, from, today)) {
            String key = normalizeFoodName(row.getName());
            FrequentFoodResponse group = groups.get(key);
            if (group == null) {
                groups.put(key, FrequentFoodResponse.builder()
                        .name(row.getName() != null ? row.getName().trim() : "")
                        .quantity(row.getQuantity())
                        .unit(row.getUnit())
                        .calories(row.getCalories())
                        .proteinG(row.getProteinG())
                        .carbsG(row.getCarbsG())
                        .fatG(row.getFatG())
                        .count(1)
                        .lastUsedAt(row.getMealDate())
                        .build());
            } else {
                group.setCount(group.getCount() + 1);
            }
        }

        return groups.values().stream()
                .filter(g -> g.getCount() >= FREQUENT_MIN_COUNT)
                .sorted(Comparator.comparingInt(FrequentFoodResponse::getCount).reversed()
                        .thenComparing(FrequentFoodResponse::getLastUsedAt, Comparator.reverseOrder()))
                .limit(size)
                .toList();
    }

    /** trim + lower-case + gộp khoảng trắng liên tiếp. */
    private static String normalizeFoodName(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * GET /nutrition/month — 2 query (meals JOIN FETCH items + weight logs) cho cả tháng.
     * Khác GET /nutrition: ngày ngoài phạm vi lịch sử của gói Free KHÔNG làm cả request 403
     * mà chỉ đánh dấu locked=true (không trả dữ liệu ngày đó) để client vẫn vẽ được lịch.
     */
    @Override
    @Transactional(readOnly = true)
    public NutritionMonthResponse getMonth(UUID accountId, String rawMonth) {
        YearMonth month = parseMonth(rawMonth);
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        int historyDays = entitlementService.limits(accountId).historyDays();
        LocalDate oldestAllowed = historyDays > 0 ? DateUtils.today().minusDays(historyDays - 1L) : null;

        Map<LocalDate, MacroTotals> totalsByDate = new HashMap<>();
        Map<LocalDate, Integer> mealCountByDate = new HashMap<>();
        for (Meal meal : mealRepository.findByAccountIdAndMealDateBetween(accountId, from, to)) {
            if (meal.getItems().isEmpty()) {
                continue;
            }
            MacroTotals mealTotals = MacroTotals.zero();
            for (MealItem item : meal.getItems()) {
                mealTotals = mealTotals.plus(MacroTotals.builder()
                        .calories(item.getCalories())
                        .proteinG(item.getProteinG())
                        .fatG(item.getFatG())
                        .carbsG(item.getCarbsG())
                        .build());
            }
            totalsByDate.merge(meal.getMealDate(), mealTotals, MacroTotals::plus);
            mealCountByDate.merge(meal.getMealDate(), 1, Integer::sum);
        }

        Map<LocalDate, Double> weightByDate = new HashMap<>();
        for (WeightLog log : weightLogRepository.findByAccountIdAndLogDateBetween(accountId, from, to)) {
            weightByDate.put(log.getLogDate(), log.getWeightKg());
        }

        List<NutritionMonthResponse.DaySummary> days = new ArrayList<>(month.lengthOfMonth());
        MacroTotals monthTotals = MacroTotals.zero();
        int loggedDays = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (oldestAllowed != null && date.isBefore(oldestAllowed)) {
                days.add(NutritionMonthResponse.DaySummary.builder().date(date).locked(true).build());
                continue;
            }
            MacroTotals dayTotals = totalsByDate.getOrDefault(date, MacroTotals.zero());
            int mealCount = mealCountByDate.getOrDefault(date, 0);
            if (mealCount > 0) {
                loggedDays++;
                monthTotals = monthTotals.plus(dayTotals);
            }
            days.add(NutritionMonthResponse.DaySummary.builder()
                    .date(date)
                    .totals(dayTotals)
                    .mealCount(mealCount)
                    .weightKg(weightByDate.get(date))
                    .locked(false)
                    .build());
        }

        return NutritionMonthResponse.builder()
                .month(month.toString())
                .targets(profileService.getCurrentTargets(accountId))
                .loggedDays(loggedDays)
                .totals(monthTotals)
                .average(averageOf(monthTotals, loggedDays))
                .days(days)
                .build();
    }

    /**
     * Parse `month` (yyyy-MM) — sai định dạng hoặc ngoài phạm vi (trước 2020-01, sau tháng
     * chứa "hôm nay + 1 ngày") → 400 invalid_date, cùng quy ước với param `date`.
     */
    private YearMonth parseMonth(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
        YearMonth month;
        try {
            month = YearMonth.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
        if (month.isBefore(YearMonth.from(DateUtils.MIN_ALLOWED_DATE))
                || month.isAfter(YearMonth.from(DateUtils.today().plusDays(1)))) {
            throw new ApiException(ErrorCode.INVALID_DATE);
        }
        return month;
    }

    private static MacroTotals averageOf(MacroTotals sum, int days) {
        if (days <= 0) {
            return MacroTotals.zero();
        }
        return MacroTotals.builder()
                .calories(roundTo1(sum.getCalories() / days))
                .proteinG(roundTo1(sum.getProteinG() / days))
                .fatG(roundTo1(sum.getFatG() / days))
                .carbsG(roundTo1(sum.getCarbsG() / days))
                .build();
    }

    private static double roundTo1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /**
     * POST /meals/score — chấm điểm thuần từ items client gửi (không đụng DB/AI), dùng lại
     * đúng {@link MealScoreCalculator} như POST /meals/analyze (xem contract 1.3).
     */
    @Override
    @Transactional(readOnly = true)
    public MealScore score(UUID accountId, MealScoreRequest request) {
        TargetsResponse targets = profileService.getCurrentTargets(accountId);
        if (targets == null) {
            return null;
        }
        Goal goal = resolveGoal(accountId);

        MacroTotals mealTotals = MacroTotals.zero();
        for (MealItemRequest item : request.getItems()) {
            mealTotals = mealTotals.plus(MacroTotals.builder()
                    .calories(item.getCalories())
                    .proteinG(item.getProteinG())
                    .fatG(item.getFatG())
                    .carbsG(item.getCarbsG())
                    .build());
        }

        Set<FoodFlag> flags = FoodFlag.parseAll(request.getFlags());

        return MealScoreCalculator.calculate(request.getMealType(), goal, targets, mealTotals, flags, request.getAiQuality());
    }

    /** Targets + goal của user để chấm điểm các meal trả về — load 1 lần mỗi request. */
    private record ScoringContext(TargetsResponse targets, Goal goal) {
    }

    private ScoringContext loadScoring(UUID accountId) {
        TargetsResponse targets = profileService.getCurrentTargets(accountId);
        return new ScoringContext(targets, targets != null ? resolveGoal(accountId) : null);
    }

    private Goal resolveGoal(UUID accountId) {
        try {
            ProfileResponse profile = profileService.getProfile(accountId);
            return profile != null ? profile.getGoal() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    @Override
    @Transactional
    public MealResponse addMealItems(UUID accountId, AddMealItemsRequest request) {
        LocalDate date = request.getDate();
        DateUtils.validateRange(date);
        entitlementService.assertHistoryAccess(accountId, date);
        MealType mealType = request.getMealType();
        validateImageKeyOwnership(accountId, request.getImageKey());

        Meal meal = mealRepository.findByAccountIdAndMealDateAndMealType(accountId, date, mealType).orElse(null);
        if (meal == null) {
            meal = createMeal(accountId, date, mealType, request);
        } else {
            if (request.getEatenTime() != null) {
                // Meal đã có mà request gửi eatenTime → ghi đè (note KHÔNG ghi đè ở đây, sửa qua PATCH).
                meal.setEatenTime(request.getEatenTime());
            }
            if (request.getSource() == MealSource.AI) {
                meal.setSource(MealSource.AI);
            }
            if (meal.getImageUrl() == null && StringUtils.hasText(request.getImageKey())) {
                // Meal đã có nhưng chưa có ảnh → cho phép gắn ảnh lần này; nếu đã có ảnh rồi thì
                // bỏ qua imageKey mới (ảnh đầu tiên thắng, không cho ghi đè qua endpoint này).
                String promoted = imageStorageService.promoteToMeal(accountId, request.getImageKey());
                meal.setImageUrl(promoted);
            }
        }

        String itemFlags = FoodFlag.toCsv(FoodFlag.parseAll(request.getFlags()));
        Integer itemAiQuality = request.getAiQuality();
        int nextPosition = meal.getItems().stream()
                .mapToInt(MealItem::getPosition)
                .max()
                .orElse(0) + 1;

        for (MealItemRequest itemRequest : request.getItems()) {
            MealItem item = MealItem.builder()
                    .meal(meal)
                    .name(itemRequest.getName().trim())
                    .quantity(itemRequest.getQuantity())
                    .unit(itemRequest.getUnit())
                    .calories(itemRequest.getCalories())
                    .proteinG(itemRequest.getProteinG())
                    .fatG(itemRequest.getFatG())
                    .carbsG(itemRequest.getCarbsG())
                    .flags(itemFlags)
                    .aiQuality(itemAiQuality)
                    .position(nextPosition++)
                    .build();
            meal.getItems().add(item);
        }

        Meal saved = mealRepository.saveAndFlush(meal);
        log.info("Thêm {} món vào meal accountId={}, date={}, mealType={}", request.getItems().size(), accountId, date, mealType);
        return toMealResponse(saved, loadScoring(accountId));
    }

    /**
     * Tạo meal mới; chống race tạo trùng (2 request cùng account+date+mealType gần như đồng
     * thời) qua unique constraint (account_id, meal_date, meal_type): bắt
     * DataIntegrityViolationException rồi load lại meal (của request thắng cuộc) thay vì lỗi 500
     * — xem contract "Chống race tạo trùng meal".
     */
    /**
     * imageKey (nếu có) PHẢI thuộc chính account đang gọi (tiền tố tmp/{accountId}/) — chặn
     * account A dùng key ảnh tạm của account B để "chiếm" ảnh của người khác.
     */
    private void validateImageKeyOwnership(UUID accountId, String imageKey) {
        if (StringUtils.hasText(imageKey) && !imageKey.startsWith("tmp/" + accountId + "/")) {
            throw new ApiException(ErrorCode.INVALID_IMAGE);
        }
    }

    private Meal createMeal(UUID accountId, LocalDate date, MealType mealType, AddMealItemsRequest request) {
        MealSource source = request.getSource() != null ? request.getSource() : MealSource.MANUAL;
        String imageUrl = null;
        if (StringUtils.hasText(request.getImageKey())) {
            imageUrl = imageStorageService.promoteToMeal(accountId, request.getImageKey());
        }
        // Không gửi eatenTime mà bữa là hôm nay → lấy giờ hiện tại (VN). Ngày khác thì để trống.
        LocalTime eatenTime = request.getEatenTime();
        if (eatenTime == null && date.equals(LocalDate.now(DateUtils.VN_ZONE))) {
            eatenTime = LocalTime.now(DateUtils.VN_ZONE).withSecond(0).withNano(0);
        }
        Meal created = Meal.builder()
                .accountId(accountId)
                .mealDate(date)
                .mealType(mealType)
                .eatenTime(eatenTime)
                .note(request.getNote())
                .source(source)
                .imageUrl(imageUrl)
                .build();
        try {
            return mealRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Race điều kiện khi tạo meal accountId={}, date={}, mealType={}: {}", accountId, date, mealType, ex.getMessage());
            return mealRepository.findByAccountIdAndMealDateAndMealType(accountId, date, mealType)
                    .orElseThrow(() -> ex);
        }
    }

    @Override
    @Transactional
    public MealResponse patchMeal(UUID accountId, UUID mealId, JsonNode body) {
        Meal meal = mealRepository.findWithItemsByIdAndAccountId(mealId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.MEAL_NOT_FOUND));
        entitlementService.assertHistoryAccess(accountId, meal.getMealDate());

        if (body != null && body.has("eatenTime")) {
            JsonNode node = body.get("eatenTime");
            if (node == null || node.isNull()) {
                meal.setEatenTime(null);
            } else {
                meal.setEatenTime(parseEatenTime(node.asText()));
            }
        }

        if (body != null && body.has("note")) {
            JsonNode node = body.get("note");
            if (node == null || node.isNull()) {
                meal.setNote(null);
            } else {
                String note = node.asText();
                if (note.length() > 255) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR, "Ghi chú tối đa 255 ký tự");
                }
                meal.setNote(note);
            }
        }

        Meal saved = mealRepository.saveAndFlush(meal);
        return toMealResponse(saved, loadScoring(accountId));
    }

    private LocalTime parseEatenTime(String raw) {
        try {
            return LocalTime.parse(raw);
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "eatenTime không hợp lệ (định dạng HH:mm)");
        }
    }

    @Override
    @Transactional
    public MealResponse updateItem(UUID accountId, UUID mealId, UUID itemId, MealItemRequest request) {
        Meal meal = mealRepository.findWithItemsByIdAndAccountId(mealId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.MEAL_NOT_FOUND));
        entitlementService.assertHistoryAccess(accountId, meal.getMealDate());

        MealItem item = findItemOrThrow(meal, itemId);

        item.setName(request.getName().trim());
        item.setQuantity(request.getQuantity());
        item.setUnit(request.getUnit());
        item.setCalories(request.getCalories());
        item.setProteinG(request.getProteinG());
        item.setFatG(request.getFatG());
        item.setCarbsG(request.getCarbsG());

        Meal saved = mealRepository.saveAndFlush(meal);
        return toMealResponse(saved, loadScoring(accountId));
    }

    @Override
    @Transactional
    public MealResponse deleteItem(UUID accountId, UUID mealId, UUID itemId) {
        Meal meal = mealRepository.findWithItemsByIdAndAccountId(mealId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.MEAL_NOT_FOUND));
        entitlementService.assertHistoryAccess(accountId, meal.getMealDate());

        MealItem item = findItemOrThrow(meal, itemId);
        meal.getItems().remove(item);

        if (meal.getItems().isEmpty()) {
            LocalDate date = meal.getMealDate();
            MealType type = meal.getMealType();
            mealRepository.delete(meal);
            if (StringUtils.hasText(meal.getImageUrl())) {
                imageStorageService.delete(meal.getImageUrl());
            }
            log.info("Xóa món cuối cùng → xóa luôn meal accountId={}, mealId={}", accountId, mealId);
            return emptySlot(date, type);
        }

        Meal saved = mealRepository.saveAndFlush(meal);
        return toMealResponse(saved, loadScoring(accountId));
    }

    @Override
    @Transactional
    public void deleteMeal(UUID accountId, UUID mealId) {
        Meal meal = mealRepository.findByIdAndAccountId(mealId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.MEAL_NOT_FOUND));
        entitlementService.assertHistoryAccess(accountId, meal.getMealDate());
        mealRepository.delete(meal);
        if (StringUtils.hasText(meal.getImageUrl())) {
            imageStorageService.delete(meal.getImageUrl());
        }
        log.info("Xóa meal accountId={}, mealId={}", accountId, mealId);
    }

    private MealItem findItemOrThrow(Meal meal, UUID itemId) {
        return meal.getItems().stream()
                .filter(item -> item.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.MEAL_ITEM_NOT_FOUND));
    }

    private MealResponse toMealResponse(Meal meal, ScoringContext scoring) {
        List<MealItemResponse> items = meal.getItems().stream()
                .sorted(Comparator.comparing(MealItem::getPosition))
                .map(this::toItemResponse)
                .toList();

        MacroTotals totals = items.stream()
                .map(item -> MacroTotals.builder()
                        .calories(item.getCalories())
                        .proteinG(item.getProteinG())
                        .fatG(item.getFatG())
                        .carbsG(item.getCarbsG())
                        .build())
                .reduce(MacroTotals.zero(), MacroTotals::plus);

        MealScore score = null;
        if (scoring.targets() != null && !items.isEmpty()) {
            Set<FoodFlag> flags = EnumSet.noneOf(FoodFlag.class);
            meal.getItems().forEach(item -> flags.addAll(FoodFlag.fromCsv(item.getFlags())));
            Integer aiQuality = computeMealAiQuality(meal.getItems());
            score = MealScoreCalculator.calculate(meal.getMealType(), scoring.goal(), scoring.targets(), totals, flags, aiQuality);
        }

        return MealResponse.builder()
                .id(meal.getId())
                .mealType(meal.getMealType())
                .date(meal.getMealDate())
                .eatenTime(meal.getEatenTime())
                .note(meal.getNote())
                .imageUrl(resolveImageUrl(meal.getImageUrl()))
                .source(meal.getSource())
                .totals(totals)
                .items(items)
                .score(score)
                .build();
    }

    /**
     * QUALITY của bữa đã lưu = trung bình có trọng số calo của điểm quality từng món: món có
     * ai_quality → dùng nó; món không có → điểm rule từ flags CỦA MÓN ĐÓ (xem
     * MealScoreCalculator#ruleQualityPoints). Tổng calo = 0 → trung bình thường (không trọng số).
     * Trả về null (→ MealScoreCalculator dùng rule theo flags union, qualitySource=RULE) nếu
     * KHÔNG có món nào có ai_quality — tức không đổi hành vi so với trước khi có tính năng này.
     */
    private Integer computeMealAiQuality(List<MealItem> items) {
        boolean hasAnyAiQuality = items.stream().anyMatch(item -> item.getAiQuality() != null);
        if (!hasAnyAiQuality) {
            return null;
        }
        double weightedSum = 0;
        double weightTotal = 0;
        double simpleSum = 0;
        for (MealItem item : items) {
            int itemQuality = item.getAiQuality() != null
                    ? item.getAiQuality()
                    : MealScoreCalculator.ruleQualityPoints(FoodFlag.fromCsv(item.getFlags()));
            double weight = item.getCalories() != null ? item.getCalories() : 0.0;
            weightedSum += itemQuality * weight;
            weightTotal += weight;
            simpleSum += itemQuality;
        }
        double average = weightTotal > 0 ? weightedSum / weightTotal : simpleSum / items.size();
        return (int) Math.round(average);
    }

    /**
     * `meals.image_url` lưu OBJECT KEY (không phải URL) — trả về client dạng URL GET có chữ ký,
     * hết hạn theo app.storage.r2.presign-ttl-minutes. Giá trị cũ (nếu có) đã là http(s) URL đầy
     * đủ thì giữ nguyên, không presign lại.
     */
    private String resolveImageUrl(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        if (stored.startsWith("http://") || stored.startsWith("https://")) {
            return stored;
        }
        return imageStorageService.presignGet(stored);
    }

    private MealItemResponse toItemResponse(MealItem item) {
        return MealItemResponse.builder()
                .id(item.getId())
                .name(item.getName())
                .quantity(item.getQuantity())
                .unit(item.getUnit())
                .calories(item.getCalories())
                .proteinG(item.getProteinG())
                .fatG(item.getFatG())
                .carbsG(item.getCarbsG())
                .build();
    }

    /** Slot trống: id null, eatenTime null, items [], totals toàn 0, source MANUAL (xem contract). */
    private MealResponse emptySlot(LocalDate date, MealType type) {
        return MealResponse.builder()
                .id(null)
                .mealType(type)
                .date(date)
                .eatenTime(null)
                .note(null)
                .imageUrl(null)
                .source(MealSource.MANUAL)
                .totals(MacroTotals.zero())
                .items(List.of())
                .build();
    }
}
