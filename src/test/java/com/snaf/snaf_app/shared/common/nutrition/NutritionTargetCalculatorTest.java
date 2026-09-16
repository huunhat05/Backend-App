package com.snaf.snaf_app.shared.common.nutrition;

import com.snaf.snaf_app.shared.common.dto.TargetsResponse;
import com.snaf.snaf_app.shared.common.enums.ActivityLevel;
import com.snaf.snaf_app.shared.common.enums.Gender;
import com.snaf.snaf_app.shared.common.enums.Goal;
import com.snaf.snaf_app.shared.common.util.DateUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cho NutritionTargetCalculator — công thức Mifflin-St Jeor (xem contract mục
 * "Công thức mục tiêu"). Mọi dob dùng trong test đều được tính là "today().minusYears(N)"
 * (thay vì mốc ngày cố định) để tuổi luôn chính xác bằng N bất kể ngày chạy test — tránh
 * test bị flaky/rớt khi chạy ở năm sau.
 */
class NutritionTargetCalculatorTest {

    private final NutritionTargetCalculator calculator = new NutritionTargetCalculator();

    /** dob sao cho tuổi tính tới "hôm nay" (VN zone) đúng bằng {@code years}. */
    private static LocalDate dobForAge(int years) {
        // ngày 15 để tránh vướng edge-case 29/02 (năm nhuận) khi trừ năm
        return DateUtils.today().minusYears(years).withDayOfMonth(
                Math.min(15, DateUtils.today().getDayOfMonth()));
    }

    // ── calculateAge ────────────────────────────────────────────────

    @Nested
    @DisplayName("calculateAge()")
    class CalculateAge {

        @Test
        @DisplayName("dob đúng N năm trước (đã qua sinh nhật năm nay) -> tuổi = N")
        void dobExactlyNYearsAgo_returnsN() {
            LocalDate dob = DateUtils.today().minusYears(30);
            assertThat(calculator.calculateAge(dob)).isEqualTo(30);
        }

        @Test
        @DisplayName("dob khiến sinh nhật năm nay CHƯA tới -> tuổi = N-1")
        void dobBirthdayNotYetOccurredThisYear_returnsNMinus1() {
            // dob = hôm nay - N năm + 1 ngày => "ngày sinh" (mm/dd) rơi vào NGÀY MAI so với
            // hôm nay -> sinh nhật năm nay chưa tới -> tuổi thực = N - 1 (Period tự xử lý đúng).
            LocalDate dob = DateUtils.today().minusYears(30).plusDays(1);
            assertThat(calculator.calculateAge(dob)).isEqualTo(29);
        }

        @Test
        @DisplayName("dob = hôm nay -> tuổi = 0")
        void dobIsToday_returnsZero() {
            assertThat(calculator.calculateAge(DateUtils.today())).isZero();
        }

        @Test
        @DisplayName("dob null -> NullPointerException (hành vi hiện tại, không tự validate null)")
        void dobNull_throwsNullPointerException() {
            assertThatThrownBy(() -> calculator.calculateAge(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    // ── calculate() — BMR/TDEE/calories/macro, tham số hóa ─────────────

    @Nested
    @DisplayName("calculate() — công thức Mifflin-St Jeor, tham số hóa nhiều tổ hợp")
    class Calculate {

        /**
         * Mỗi case: age, gender, heightCm, weightKg, activityLevel, goal,
         * expectedCalories, expectedProteinG, expectedFatG, expectedCarbsG
         * (giá trị tính tay theo đúng công thức trong contract/impl).
         */
        static Stream<Arguments> cases() {
            return Stream.of(
                    // MALE + MODERATE(1.55) + MAINTAIN(0) — case chuẩn, không chạm sàn
                    Arguments.of(30, Gender.MALE, 175.0, 70.0, ActivityLevel.MODERATE, Goal.MAINTAIN,
                            2560, 126, 71, 354),
                    // FEMALE + SEDENTARY(1.2) + LOSE(-500) — chạm SÀN 1200 kcal
                    Arguments.of(25, Gender.FEMALE, 160.0, 55.0, ActivityLevel.SEDENTARY, Goal.LOSE,
                            1200, 99, 33, 126),
                    // OTHER + ACTIVE(1.725) + GAIN(+300)
                    Arguments.of(40, Gender.OTHER, 180.0, 90.0, ActivityLevel.ACTIVE, Goal.GAIN,
                            3310, 162, 92, 459),
                    // MALE + VERY_ACTIVE(1.9) + MAINTAIN(0)
                    Arguments.of(20, Gender.MALE, 170.0, 65.0, ActivityLevel.VERY_ACTIVE, Goal.MAINTAIN,
                            3070, 117, 85, 459),
                    // FEMALE + LIGHT(1.375) + LOSE(-500)
                    Arguments.of(35, Gender.FEMALE, 165.0, 60.0, ActivityLevel.LIGHT, Goal.LOSE,
                            1280, 108, 36, 132)
            );
        }

        @ParameterizedTest(name = "[{index}] age={0} gender={1} h={2} w={3} activity={4} goal={5} -> "
                + "calories={6} proteinG={7} fatG={8} carbsG={9}")
        @MethodSource("cases")
        void calculate_computesExpectedTargets(int age, Gender gender, double heightCm, double weightKg,
                                                 ActivityLevel activityLevel, Goal goal,
                                                 int expectedCalories, int expectedProteinG,
                                                 int expectedFatG, int expectedCarbsG) {
            LocalDate dob = dobForAge(age);

            TargetsResponse result = calculator.calculate(dob, gender, heightCm, weightKg, activityLevel, goal);

            assertThat(result.getCalories()).isEqualTo(expectedCalories);
            assertThat(result.getProteinG()).isEqualTo(expectedProteinG);
            assertThat(result.getFatG()).isEqualTo(expectedFatG);
            assertThat(result.getCarbsG()).isEqualTo(expectedCarbsG);
        }

        @Test
        @DisplayName("calories luôn là bội số của 10 (làm tròn tới bội số 10 gần nhất)")
        void calories_alwaysRoundedToNearestTen() {
            LocalDate dob = dobForAge(33);
            TargetsResponse result = calculator.calculate(dob, Gender.MALE, 172.3, 68.7,
                    ActivityLevel.MODERATE, Goal.MAINTAIN);

            assertThat(result.getCalories() % 10).isZero();
        }

        @Test
        @DisplayName("calo tính ra dưới 1200 -> áp sàn đúng 1200 (không làm tròn xuống dưới sàn)")
        void belowFloor_isClampedToMinCalories() {
            // Tính tay: FEMALE tuổi 60, cao 150, nặng 40, SEDENTARY, LOSE ->
            // bmr = 10*40 + 6.25*150 - 5*60 - 161 = 400+937.5-300-161 = 876.5
            // tdee = 876.5*1.2 = 1051.8; raw = 1051.8-500 = 551.8 -> dưới sàn 1200
            LocalDate dob = dobForAge(60);
            TargetsResponse result = calculator.calculate(dob, Gender.FEMALE, 150.0, 40.0,
                    ActivityLevel.SEDENTARY, Goal.LOSE);

            assertThat(result.getCalories()).isEqualTo(1200);
        }

        @Test
        @DisplayName("proteinG luôn = round(1.8 * weightKg), không phụ thuộc calo")
        void proteinG_alwaysMatchesWeightFormula() {
            LocalDate dob = dobForAge(28);
            TargetsResponse result = calculator.calculate(dob, Gender.MALE, 180.0, 82.5,
                    ActivityLevel.ACTIVE, Goal.GAIN);

            // 1.8 * 82.5 = 148.5 -> Math.round(148.5) = 149 (round half up)
            assertThat(result.getProteinG()).isEqualTo(149);
        }

        @Test
        @DisplayName("carbsG không bao giờ âm (sàn 0 khi macro protein+fat đã vượt tổng calo)")
        void carbsG_neverNegative() {
            // Cân rất nặng -> proteinG rất lớn (1.8*weight) có thể vượt calo cho phép,
            // carbsG phải bị chặn ở 0 thay vì ra số âm.
            LocalDate dob = dobForAge(70);
            TargetsResponse result = calculator.calculate(dob, Gender.FEMALE, 150.0, 250.0,
                    ActivityLevel.SEDENTARY, Goal.LOSE);

            assertThat(result.getCarbsG()).isGreaterThanOrEqualTo(0);
        }

        @Test
        @DisplayName("dob null -> NullPointerException (calculateAge không tự validate null)")
        void dobNull_throwsNullPointerException() {
            assertThatThrownBy(() -> calculator.calculate(null, Gender.MALE, 170.0, 65.0,
                    ActivityLevel.MODERATE, Goal.MAINTAIN))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("gender null -> NullPointerException (gender.getBmrOffset() dereference trực tiếp)")
        void genderNull_throwsNullPointerException() {
            LocalDate dob = dobForAge(30);
            assertThatThrownBy(() -> calculator.calculate(dob, null, 170.0, 65.0,
                    ActivityLevel.MODERATE, Goal.MAINTAIN))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("activityLevel null -> NullPointerException")
        void activityLevelNull_throwsNullPointerException() {
            LocalDate dob = dobForAge(30);
            assertThatThrownBy(() -> calculator.calculate(dob, Gender.MALE, 170.0, 65.0,
                    null, Goal.MAINTAIN))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("goal null -> NullPointerException")
        void goalNull_throwsNullPointerException() {
            LocalDate dob = dobForAge(30);
            assertThatThrownBy(() -> calculator.calculate(dob, Gender.MALE, 170.0, 65.0,
                    ActivityLevel.MODERATE, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }
}
