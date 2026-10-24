package com.snaf.snaf_app.modules.nutrition.services.impl;

import com.snaf.snaf_app.modules.nutrition.dto.request.AddMealItemsRequest;
import com.snaf.snaf_app.modules.nutrition.dto.request.MealItemRequest;
import com.snaf.snaf_app.modules.nutrition.dto.response.MealResponse;
import com.snaf.snaf_app.modules.nutrition.dto.response.NutritionDayResponse;
import com.snaf.snaf_app.modules.nutrition.entity.Meal;
import com.snaf.snaf_app.modules.nutrition.entity.MealItem;
import com.snaf.snaf_app.modules.nutrition.enums.MealSource;
import com.snaf.snaf_app.modules.nutrition.enums.MealType;
import com.snaf.snaf_app.modules.nutrition.repository.MealRepository;
import com.snaf.snaf_app.modules.profile.entity.WeightLog;
import com.snaf.snaf_app.modules.profile.repository.WeightLogRepository;
import com.snaf.snaf_app.modules.profile.services.ProfileService;
import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test cho MealServiceImpl (B2 — nhật ký bữa ăn). ProfileService/WeightLogRepository
 * bị mock (tầng của chúng test riêng ở module profile) — chỉ verify MealServiceImpl gọi
 * đúng và dùng đúng kết quả trả về.
 */
@ExtendWith(MockitoExtension.class)
class MealServiceImplTest {

    @Mock private MealRepository mealRepository;
    @Mock private WeightLogRepository weightLogRepository;
    @Mock private ProfileService profileService;
    @Mock private com.snaf.snaf_app.modules.subscription.services.EntitlementService entitlementService;

    @InjectMocks
    private MealServiceImpl mealService;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private MealItem item(UUID id, String name, double calories, double protein, double fat, double carbs, int position) {
        return MealItem.builder()
                .id(id)
                .name(name)
                .quantity(1.0)
                .unit("phần")
                .calories(calories)
                .proteinG(protein)
                .fatG(fat)
                .carbsG(carbs)
                .position(position)
                .build();
    }

    private Meal meal(UUID id, LocalDate date, MealType type, LocalTime eatenTime, String note, List<MealItem> items) {
        Meal m = Meal.builder()
                .id(id)
                .accountId(ACCOUNT_ID)
                .mealDate(date)
                .mealType(type)
                .eatenTime(eatenTime)
                .note(note)
                .source(MealSource.MANUAL)
                .items(new ArrayList<>(items))
                .build();
        items.forEach(i -> i.setMeal(m));
        return m;
    }

    private MealItemRequest itemRequest(String name, Double calories, Double protein, Double fat, Double carbs) {
        return MealItemRequest.builder()
                .name(name)
                .quantity(1.0)
                .unit("phần")
                .calories(calories)
                .proteinG(protein)
                .fatG(fat)
                .carbsG(carbs)
                .build();
    }

    // ── getDay ──────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getDay")
    class GetDay {

        @Test
        @DisplayName("no meals in the day -> returns all 4 empty slots in BREAKFAST/LUNCH/DINNER/SNACK order")
        void getDay_noMeals_returnsFourEmptySlotsInOrder() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            when(mealRepository.findByAccountIdAndMealDate(ACCOUNT_ID, date)).thenReturn(List.of());
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, date)).thenReturn(Optional.empty());
            when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

            NutritionDayResponse result = mealService.getDay(ACCOUNT_ID, "2026-09-15");

            assertThat(result.getMeals()).hasSize(4);
            assertThat(result.getMeals().get(0).getMealType()).isEqualTo(MealType.BREAKFAST);
            assertThat(result.getMeals().get(1).getMealType()).isEqualTo(MealType.LUNCH);
            assertThat(result.getMeals().get(2).getMealType()).isEqualTo(MealType.DINNER);
            assertThat(result.getMeals().get(3).getMealType()).isEqualTo(MealType.SNACK);
            result.getMeals().forEach(slot -> {
                assertThat(slot.getId()).isNull();
                assertThat(slot.getEatenTime()).isNull();
                assertThat(slot.getItems()).isEmpty();
                assertThat(slot.getSource()).isEqualTo(MealSource.MANUAL);
                assertThat(slot.getTotals().getCalories()).isEqualTo(0.0);
                assertThat(slot.getTotals().getProteinG()).isEqualTo(0.0);
                assertThat(slot.getTotals().getFatG()).isEqualTo(0.0);
                assertThat(slot.getTotals().getCarbsG()).isEqualTo(0.0);
            });
            assertThat(result.getTotals().getCalories()).isEqualTo(0.0);
            assertThat(result.getWeightKg()).isNull();
        }

        @Test
        @DisplayName("totals are summed per meal and per day; items sorted by position")
        void getDay_withMeals_sumsPerMealAndDay_itemsSortedByPosition() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            MealItem itemB = item(UUID.randomUUID(), "Item B", 100, 5, 2, 10, 2);
            MealItem itemA = item(UUID.randomUUID(), "Item A", 200, 10, 4, 20, 1);
            Meal breakfast = meal(UUID.randomUUID(), date, MealType.BREAKFAST, LocalTime.of(7, 0), null,
                    new ArrayList<>(List.of(itemB, itemA))); // deliberately out of position order
            MealItem lunchItem = item(UUID.randomUUID(), "Cơm", 600, 30, 20, 75, 1);
            Meal lunch = meal(UUID.randomUUID(), date, MealType.LUNCH, LocalTime.of(12, 0), null,
                    new ArrayList<>(List.of(lunchItem)));

            when(mealRepository.findByAccountIdAndMealDate(ACCOUNT_ID, date)).thenReturn(List.of(breakfast, lunch));
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, date)).thenReturn(Optional.empty());
            when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

            NutritionDayResponse result = mealService.getDay(ACCOUNT_ID, "2026-09-15");

            MealResponse breakfastResponse = result.getMeals().get(0);
            assertThat(breakfastResponse.getItems()).extracting("name").containsExactly("Item A", "Item B");
            assertThat(breakfastResponse.getTotals().getCalories()).isEqualTo(300.0);
            assertThat(breakfastResponse.getTotals().getProteinG()).isEqualTo(15.0);

            MealResponse lunchResponse = result.getMeals().get(1);
            assertThat(lunchResponse.getTotals().getCalories()).isEqualTo(600.0);

            // day totals = breakfast (300) + lunch (600) + dinner (0) + snack (0)
            assertThat(result.getTotals().getCalories()).isEqualTo(900.0);
            assertThat(result.getTotals().getProteinG()).isEqualTo(45.0);
        }

        @Test
        @DisplayName("weightKg comes from WeightLogRepository for the exact date, null when no log")
        void getDay_weightLogPresent_returnsWeightKg() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            when(mealRepository.findByAccountIdAndMealDate(ACCOUNT_ID, date)).thenReturn(List.of());
            WeightLog log = WeightLog.builder().id(UUID.randomUUID()).accountId(ACCOUNT_ID).logDate(date).weightKg(64.8).build();
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, date)).thenReturn(Optional.of(log));
            when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(null);

            NutritionDayResponse result = mealService.getDay(ACCOUNT_ID, "2026-09-15");

            assertThat(result.getWeightKg()).isEqualTo(64.8);
        }

        @Test
        @DisplayName("targets come straight from ProfileService.getCurrentTargets")
        void getDay_targetsFromProfileService() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            when(mealRepository.findByAccountIdAndMealDate(ACCOUNT_ID, date)).thenReturn(List.of());
            when(weightLogRepository.findByAccountIdAndLogDate(ACCOUNT_ID, date)).thenReturn(Optional.empty());
            TargetsResponse targets = TargetsResponse.builder().calories(2030).proteinG(118).fatG(56).carbsG(263).build();
            when(profileService.getCurrentTargets(ACCOUNT_ID)).thenReturn(targets);

            NutritionDayResponse result = mealService.getDay(ACCOUNT_ID, "2026-09-15");

            assertThat(result.getTargets()).isEqualTo(targets);
        }

        @Test
        @DisplayName("malformed date string -> INVALID_DATE (no repository calls made)")
        void getDay_malformedDateString_throwsInvalidDate() {

            assertThatThrownBy(() -> mealService.getDay(ACCOUNT_ID, "not-a-date"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
            verify(mealRepository, never()).findByAccountIdAndMealDate(any(), any());
        }

        @Test
        @DisplayName("date before MIN_ALLOWED_DATE (2020-01-01) -> INVALID_DATE")
        void getDay_dateBeforeMinAllowed_throwsInvalidDate() {

            assertThatThrownBy(() -> mealService.getDay(ACCOUNT_ID, "2019-12-31"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("date more than 1 day in the future -> INVALID_DATE")
        void getDay_dateTooFarInFuture_throwsInvalidDate() {
            String tooFar = DateUtils.today().plusDays(2).toString();

            assertThatThrownBy(() -> mealService.getDay(ACCOUNT_ID, tooFar))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }
    }

    // ── addMealItems ────────────────────────────────────────────────────

    @Nested
    @DisplayName("addMealItems")
    class AddMealItems {

        @Test
        @DisplayName("no existing meal -> creates a new MANUAL meal with eatenTime/note from the request")
        void addMealItems_noExistingMeal_createsNewMeal() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.LUNCH).eatenTime(LocalTime.of(12, 15)).note("ghi chú")
                    .items(List.of(itemRequest("Cơm tấm", 600.0, 30.0, 20.0, 75.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.LUNCH))
                    .thenReturn(Optional.empty());
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.addMealItems(ACCOUNT_ID, request);

            ArgumentCaptor<Meal> captor = ArgumentCaptor.forClass(Meal.class);
            verify(mealRepository, times(2)).saveAndFlush(captor.capture());
            Meal savedMeal = captor.getValue();
            assertThat(savedMeal.getSource()).isEqualTo(MealSource.MANUAL);
            assertThat(savedMeal.getEatenTime()).isEqualTo(LocalTime.of(12, 15));
            assertThat(savedMeal.getNote()).isEqualTo("ghi chú");
            assertThat(savedMeal.getItems()).hasSize(1);
            assertThat(savedMeal.getItems().get(0).getPosition()).isEqualTo(1);
            assertThat(result.getItems()).hasSize(1);
        }

        @Test
        @DisplayName("existing meal -> appended items continue position numbering from max+1")
        void addMealItems_existingMeal_appendsWithContinuingPosition() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            MealItem existingItem1 = item(UUID.randomUUID(), "Item 1", 100, 5, 2, 10, 1);
            MealItem existingItem2 = item(UUID.randomUUID(), "Item 2", 100, 5, 2, 10, 2);
            Meal existingMeal = meal(UUID.randomUUID(), date, MealType.BREAKFAST, LocalTime.of(7, 0), "old note",
                    new ArrayList<>(List.of(existingItem1, existingItem2)));

            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.BREAKFAST)
                    .items(List.of(
                            itemRequest("Item 3", 50.0, 2.0, 1.0, 5.0),
                            itemRequest("Item 4", 60.0, 3.0, 1.0, 6.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.BREAKFAST))
                    .thenReturn(Optional.of(existingMeal));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.addMealItems(ACCOUNT_ID, request);

            // no createMeal path here -> saveAndFlush called exactly once (the outer call)
            verify(mealRepository, times(1)).saveAndFlush(any(Meal.class));
            assertThat(existingMeal.getItems()).hasSize(4);
            assertThat(existingMeal.getItems()).extracting(MealItem::getPosition).containsExactly(1, 2, 3, 4);
            assertThat(result.getItems()).hasSize(4);
        }

        @Test
        @DisplayName("item name is trimmed before saving")
        void addMealItems_itemNameTrimmed() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.SNACK)
                    .items(List.of(itemRequest("  Phở bò  ", 450.0, 25.0, 12.0, 60.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.SNACK))
                    .thenReturn(Optional.empty());
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.addMealItems(ACCOUNT_ID, request);

            assertThat(result.getItems().get(0).getName()).isEqualTo("Phở bò");
        }

        @Test
        @DisplayName("existing meal + eatenTime in request overwrites eatenTime but does NOT overwrite note")
        void addMealItems_existingMealWithEatenTime_overwritesEatenTimeNotNote() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            MealItem existingItem = item(UUID.randomUUID(), "Item 1", 100, 5, 2, 10, 1);
            Meal existingMeal = meal(UUID.randomUUID(), date, MealType.DINNER, null, "old note",
                    new ArrayList<>(List.of(existingItem)));

            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.DINNER).eatenTime(LocalTime.of(19, 30)).note("new note (should be ignored)")
                    .items(List.of(itemRequest("Item 2", 50.0, 2.0, 1.0, 5.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.DINNER))
                    .thenReturn(Optional.of(existingMeal));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            mealService.addMealItems(ACCOUNT_ID, request);

            assertThat(existingMeal.getEatenTime()).isEqualTo(LocalTime.of(19, 30));
            assertThat(existingMeal.getNote()).isEqualTo("old note");
        }

        @Test
        @DisplayName("race: saveAndFlush throws DataIntegrityViolationException while creating -> reloads the winning meal and appends")
        void addMealItems_raceCondition_reloadsExistingMeal() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            MealItem winnerItem = item(UUID.randomUUID(), "Winner item", 100, 5, 2, 10, 1);
            Meal winnerMeal = meal(UUID.randomUUID(), date, MealType.BREAKFAST, null, null,
                    new ArrayList<>(List.of(winnerItem)));

            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.BREAKFAST)
                    .items(List.of(itemRequest("New item", 50.0, 2.0, 1.0, 5.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.BREAKFAST))
                    .thenReturn(Optional.empty(), Optional.of(winnerMeal));
            DataIntegrityViolationException raceEx = new DataIntegrityViolationException("unique violation");
            when(mealRepository.saveAndFlush(any(Meal.class)))
                    .thenThrow(raceEx)
                    .thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.addMealItems(ACCOUNT_ID, request);

            verify(mealRepository, times(2)).findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.BREAKFAST);
            assertThat(winnerMeal.getItems()).hasSize(2);
            assertThat(result.getItems()).hasSize(2);
        }

        @Test
        @DisplayName("race: reload after DataIntegrityViolationException also finds nothing -> rethrows the original exception")
        void addMealItems_raceCondition_reloadEmpty_rethrowsOriginalException() {
            LocalDate date = LocalDate.of(2026, 9, 15);
            AddMealItemsRequest request = AddMealItemsRequest.builder()
                    .date(date).mealType(MealType.BREAKFAST)
                    .items(List.of(itemRequest("New item", 50.0, 2.0, 1.0, 5.0)))
                    .build();

            when(mealRepository.findByAccountIdAndMealDateAndMealType(ACCOUNT_ID, date, MealType.BREAKFAST))
                    .thenReturn(Optional.empty(), Optional.empty());
            DataIntegrityViolationException raceEx = new DataIntegrityViolationException("unique violation");
            when(mealRepository.saveAndFlush(any(Meal.class))).thenThrow(raceEx);

            assertThatThrownBy(() -> mealService.addMealItems(ACCOUNT_ID, request))
                    .isSameAs(raceEx);
        }
    }

    // ── patchMeal ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("patchMeal")
    class PatchMeal {

        private JsonNode node(String json) {
            return MAPPER.readTree(json);
        }

        @Test
        @DisplayName("meal not found (or belongs to another account) -> MEAL_NOT_FOUND")
        void patchMeal_mealNotFound_throwsMealNotFound() {
            UUID mealId = UUID.randomUUID();
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> mealService.patchMeal(ACCOUNT_ID, mealId, node("{}")))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_NOT_FOUND);
        }

        @Test
        @DisplayName("body with eatenTime string -> updates eatenTime")
        void patchMeal_eatenTimeString_updatesEatenTime() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, LocalTime.of(6, 0), null, List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"eatenTime\":\"07:45\"}"));

            assertThat(result.getEatenTime()).isEqualTo(LocalTime.of(7, 45));
        }

        @Test
        @DisplayName("body with eatenTime: null -> clears eatenTime")
        void patchMeal_eatenTimeNull_clearsEatenTime() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, LocalTime.of(6, 0), null, List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"eatenTime\":null}"));

            assertThat(result.getEatenTime()).isNull();
        }

        @Test
        @DisplayName("eatenTime field absent from body -> left unchanged")
        void patchMeal_eatenTimeAbsent_leavesUnchanged() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, LocalTime.of(6, 0), null, List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"note\":\"x\"}"));

            assertThat(result.getEatenTime()).isEqualTo(LocalTime.of(6, 0));
        }

        @Test
        @DisplayName("invalid eatenTime string -> VALIDATION_ERROR")
        void patchMeal_invalidEatenTime_throwsValidationError() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, LocalTime.of(6, 0), null, List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"eatenTime\":\"not-a-time\"}")))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.VALIDATION_ERROR);
            verify(mealRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("note set -> updates note")
        void patchMeal_noteSet_updatesNote() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, "old", List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"note\":\"new note\"}"));

            assertThat(result.getNote()).isEqualTo("new note");
        }

        @Test
        @DisplayName("note: null -> clears note")
        void patchMeal_noteNull_clearsNote() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, "old", List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"note\":null}"));

            assertThat(result.getNote()).isNull();
        }

        @Test
        @DisplayName("note field absent from body -> left unchanged")
        void patchMeal_noteAbsent_leavesUnchanged() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, "old", List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"eatenTime\":\"08:00\"}"));

            assertThat(result.getNote()).isEqualTo("old");
        }

        @Test
        @DisplayName("note longer than 255 characters -> VALIDATION_ERROR")
        void patchMeal_noteTooLong_throwsValidationError() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, "old", List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            String tooLong = "a".repeat(256);

            assertThatThrownBy(() -> mealService.patchMeal(ACCOUNT_ID, mealId, node("{\"note\":\"" + tooLong + "\"}")))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.VALIDATION_ERROR);
            verify(mealRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("null body -> no-op (meal saved unchanged)")
        void patchMeal_nullBody_noOp() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, LocalTime.of(6, 0), "old", List.of());
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.patchMeal(ACCOUNT_ID, mealId, null);

            assertThat(result.getEatenTime()).isEqualTo(LocalTime.of(6, 0));
            assertThat(result.getNote()).isEqualTo("old");
        }
    }

    // ── updateItem ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateItem")
    class UpdateItem {

        @Test
        @DisplayName("meal not found -> MEAL_NOT_FOUND")
        void updateItem_mealNotFound_throwsMealNotFound() {
            UUID mealId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> mealService.updateItem(ACCOUNT_ID, mealId, itemId, itemRequest("x", 1.0, 1.0, 1.0, 1.0)))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_NOT_FOUND);
        }

        @Test
        @DisplayName("item does not belong to the meal -> MEAL_ITEM_NOT_FOUND")
        void updateItem_itemNotInMeal_throwsMealItemNotFound() {
            UUID mealId = UUID.randomUUID();
            MealItem existingItem = item(UUID.randomUUID(), "Item 1", 100, 5, 2, 10, 1);
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, null, List.of(existingItem));
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));

            UUID foreignItemId = UUID.randomUUID();
            assertThatThrownBy(() -> mealService.updateItem(ACCOUNT_ID, mealId, foreignItemId, itemRequest("x", 1.0, 1.0, 1.0, 1.0)))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_ITEM_NOT_FOUND);
        }

        @Test
        @DisplayName("updates all item fields and trims the name")
        void updateItem_updatesFieldsAndTrimsName() {
            UUID mealId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            MealItem existingItem = item(itemId, "Old name", 100, 5, 2, 10, 1);
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, null, List.of(existingItem));
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealItemRequest request = itemRequest("  New name  ", 300.0, 15.0, 8.0, 30.0);
            MealResponse result = mealService.updateItem(ACCOUNT_ID, mealId, itemId, request);

            assertThat(result.getItems()).hasSize(1);
            assertThat(result.getItems().get(0).getName()).isEqualTo("New name");
            assertThat(result.getItems().get(0).getCalories()).isEqualTo(300.0);
            assertThat(result.getItems().get(0).getProteinG()).isEqualTo(15.0);
            assertThat(result.getItems().get(0).getFatG()).isEqualTo(8.0);
            assertThat(result.getItems().get(0).getCarbsG()).isEqualTo(30.0);
        }
    }

    // ── deleteItem ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("deleteItem")
    class DeleteItem {

        @Test
        @DisplayName("meal not found -> MEAL_NOT_FOUND")
        void deleteItem_mealNotFound_throwsMealNotFound() {
            UUID mealId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> mealService.deleteItem(ACCOUNT_ID, mealId, itemId))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_NOT_FOUND);
        }

        @Test
        @DisplayName("item does not belong to the meal -> MEAL_ITEM_NOT_FOUND")
        void deleteItem_itemNotInMeal_throwsMealItemNotFound() {
            UUID mealId = UUID.randomUUID();
            MealItem existingItem = item(UUID.randomUUID(), "Item 1", 100, 5, 2, 10, 1);
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.BREAKFAST, null, null, List.of(existingItem));
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));

            UUID foreignItemId = UUID.randomUUID();
            assertThatThrownBy(() -> mealService.deleteItem(ACCOUNT_ID, mealId, foreignItemId))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_ITEM_NOT_FOUND);
        }

        @Test
        @DisplayName("removing one of several items -> returns the remaining meal, no delete")
        void deleteItem_removingOneOfSeveral_returnsRemainingMeal() {
            UUID mealId = UUID.randomUUID();
            MealItem item1 = item(UUID.randomUUID(), "Item 1", 100, 5, 2, 10, 1);
            MealItem item2 = item(UUID.randomUUID(), "Item 2", 50, 2, 1, 5, 2);
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.LUNCH, null, null,
                    new ArrayList<>(List.of(item1, item2)));
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));
            when(mealRepository.saveAndFlush(any(Meal.class))).thenAnswer(inv -> inv.getArgument(0));

            MealResponse result = mealService.deleteItem(ACCOUNT_ID, mealId, item1.getId());

            assertThat(result.getId()).isEqualTo(mealId);
            assertThat(result.getItems()).hasSize(1);
            assertThat(result.getItems().get(0).getId()).isEqualTo(item2.getId());
            verify(mealRepository, never()).delete(any());
        }

        @Test
        @DisplayName("removing the last item deletes the meal and returns an empty slot with the same date/mealType")
        void deleteItem_removingLast_deletesMealAndReturnsEmptySlot() {
            UUID mealId = UUID.randomUUID();
            LocalDate date = LocalDate.of(2026, 9, 15);
            MealItem onlyItem = item(UUID.randomUUID(), "Only item", 100, 5, 2, 10, 1);
            Meal existing = meal(mealId, date, MealType.SNACK, LocalTime.of(15, 0), "note",
                    new ArrayList<>(List.of(onlyItem)));
            when(mealRepository.findWithItemsByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));

            MealResponse result = mealService.deleteItem(ACCOUNT_ID, mealId, onlyItem.getId());

            verify(mealRepository).delete(existing);
            verify(mealRepository, never()).saveAndFlush(any());
            assertThat(result.getId()).isNull();
            assertThat(result.getDate()).isEqualTo(date);
            assertThat(result.getMealType()).isEqualTo(MealType.SNACK);
            assertThat(result.getItems()).isEmpty();
            assertThat(result.getTotals().getCalories()).isEqualTo(0.0);
        }
    }

    // ── deleteMeal ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("deleteMeal")
    class DeleteMeal {

        @Test
        @DisplayName("meal found -> deleted")
        void deleteMeal_found_deletesMeal() {
            UUID mealId = UUID.randomUUID();
            Meal existing = meal(mealId, LocalDate.of(2026, 9, 15), MealType.LUNCH, null, null, List.of());
            when(mealRepository.findByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.of(existing));

            mealService.deleteMeal(ACCOUNT_ID, mealId);

            verify(mealRepository).delete(existing);
        }

        @Test
        @DisplayName("meal not found (or belongs to another account) -> MEAL_NOT_FOUND")
        void deleteMeal_notFound_throwsMealNotFound() {
            UUID mealId = UUID.randomUUID();
            when(mealRepository.findByIdAndAccountId(mealId, ACCOUNT_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> mealService.deleteMeal(ACCOUNT_ID, mealId))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.MEAL_NOT_FOUND);
            verify(mealRepository, never()).delete(any(Meal.class));
        }
    }

    // ── getFrequentFoods ────────────────────────────────────────────────

    /** Dòng món giả cho test gộp "món hay ăn". */
    private record Row(String name, Double quantity, String unit, Double calories, LocalDate date)
            implements MealRepository.FoodRow {
        public String getName() { return name; }
        public Double getQuantity() { return quantity; }
        public String getUnit() { return unit; }
        public Double getCalories() { return calories; }
        public Double getProteinG() { return 10.0; }
        public Double getCarbsG() { return 20.0; }
        public Double getFatG() { return 5.0; }
        public LocalDate getMealDate() { return date; }
    }

    @Nested
    @DisplayName("getFrequentFoods")
    class GetFrequentFoods {

        private void stubHistoryDays(int days) {
            when(entitlementService.limits(ACCOUNT_ID)).thenReturn(
                    new com.snaf.snaf_app.modules.subscription.config.PlanLimitsConfig.PlanLimits(1, 1, 1, days, 0));
        }

        @Test
        @DisplayName("gộp theo tên chuẩn hóa, lấy khẩu phần lần gần nhất, count>=2, sắp theo count rồi lastUsedAt")
        void groupsByNormalizedNameUsingMostRecent() {
            stubHistoryDays(0);
            LocalDate d = DateUtils.today();
            // Đã sắp mới nhất trước như query thật.
            when(mealRepository.findFoodRows(any(), any(), any())).thenReturn(List.of(
                    new Row("  Phở   Bò ", 1.0, "tô", 450.0, d),
                    new Row("Cơm tấm", 1.0, "đĩa", 600.0, d.minusDays(1)),
                    new Row("phở bò", 2.0, "tô", 800.0, d.minusDays(2)),
                    new Row("cơm tấm", 1.0, "đĩa", 550.0, d.minusDays(3)),
                    new Row("PHỞ BÒ", 1.0, "tô", 400.0, d.minusDays(4)),
                    new Row("Bánh mì", 1.0, "ổ", 300.0, d.minusDays(5))));

            var result = mealService.getFrequentFoods(ACCOUNT_ID, 6);

            assertThat(result).hasSize(2); // "Bánh mì" chỉ 1 lần -> loại
            assertThat(result.get(0).getName()).isEqualTo("Phở   Bò");
            assertThat(result.get(0).getCount()).isEqualTo(3);
            assertThat(result.get(0).getCalories()).isEqualTo(450.0);
            assertThat(result.get(0).getQuantity()).isEqualTo(1.0);
            assertThat(result.get(0).getLastUsedAt()).isEqualTo(d);
            assertThat(result.get(1).getName()).isEqualTo("Cơm tấm");
            assertThat(result.get(1).getCount()).isEqualTo(2);
            assertThat(result.get(1).getCalories()).isEqualTo(600.0);
        }

        @Test
        @DisplayName("cùng count -> lastUsedAt mới hơn đứng trước; limit kẹp 1..12")
        void tieBreaksByLastUsedAndClampsLimit() {
            stubHistoryDays(0);
            LocalDate d = DateUtils.today();
            when(mealRepository.findFoodRows(any(), any(), any())).thenReturn(List.of(
                    new Row("A", 1.0, "g", 1.0, d),
                    new Row("B", 1.0, "g", 1.0, d.minusDays(1)),
                    new Row("B", 1.0, "g", 1.0, d.minusDays(2)),
                    new Row("A", 1.0, "g", 1.0, d.minusDays(3))));

            assertThat(mealService.getFrequentFoods(ACCOUNT_ID, 0)).extracting("name").containsExactly("A");
            assertThat(mealService.getFrequentFoods(ACCOUNT_ID, 99)).extracting("name").containsExactly("A", "B");
        }

        @Test
        @DisplayName("cửa sổ 60 ngày (VN); gói Free cắt theo historyDays")
        void dateWindow() {
            stubHistoryDays(0);
            when(mealRepository.findFoodRows(any(), any(), any())).thenReturn(List.of());
            mealService.getFrequentFoods(ACCOUNT_ID, 6);
            LocalDate today = DateUtils.today();
            verify(mealRepository).findFoodRows(ACCOUNT_ID, today.minusDays(59), today);

            stubHistoryDays(7);
            mealService.getFrequentFoods(ACCOUNT_ID, 6);
            verify(mealRepository).findFoodRows(ACCOUNT_ID, today.minusDays(6), today);
        }
    }
}
