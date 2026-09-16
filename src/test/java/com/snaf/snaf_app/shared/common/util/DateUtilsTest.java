package com.snaf.snaf_app.shared.common.util;

import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test cho DateUtils — "hôm nay" theo zone Asia/Ho_Chi_Minh, parse/validate ngày dùng
 * chung cho B1 (weight_logs) và B2 (meals). Xem contract: date không trước 2020-01-01, không
 * sau hôm nay + 1 ngày -> sai -> ApiException(INVALID_DATE).
 */
class DateUtilsTest {

    @Nested
    @DisplayName("today()")
    class Today {

        @Test
        @DisplayName("trả về LocalDate.now() theo đúng zone Asia/Ho_Chi_Minh, không phải zone mặc định JVM")
        void today_usesVietnamZone() {
            LocalDate expected = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
            assertThat(DateUtils.today()).isEqualTo(expected);
        }

        @Test
        @DisplayName("VN_ZONE là hằng số Asia/Ho_Chi_Minh")
        void vnZoneConstant_isAsiaHoChiMinh() {
            assertThat(DateUtils.VN_ZONE).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }

    @Nested
    @DisplayName("parseDateParam()")
    class ParseDateParam {

        @Test
        @DisplayName("chuỗi hợp lệ yyyy-MM-dd -> parse đúng LocalDate")
        void validFormat_parsesCorrectly() {
            assertThat(DateUtils.parseDateParam("2024-05-20")).isEqualTo(LocalDate.of(2024, 5, 20));
        }

        @Test
        @DisplayName("chuỗi có khoảng trắng bao quanh -> vẫn parse đúng (được trim trước khi parse)")
        void withSurroundingWhitespace_isTrimmedThenParsed() {
            assertThat(DateUtils.parseDateParam("  2024-05-20  ")).isEqualTo(LocalDate.of(2024, 5, 20));
        }

        @Test
        @DisplayName("null -> ApiException INVALID_DATE")
        void nullValue_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseDateParam(null))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("chuỗi rỗng/blank -> ApiException INVALID_DATE")
        void blankValue_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseDateParam("   "))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("sai định dạng (dd-MM-yyyy thay vì yyyy-MM-dd) -> ApiException INVALID_DATE")
        void wrongFormat_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseDateParam("20-05-2024"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("ngày không tồn tại (2024-02-30) -> ApiException INVALID_DATE")
        void nonExistentCalendarDate_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseDateParam("2024-02-30"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("chuỗi hoàn toàn không phải ngày (\"abc\") -> ApiException INVALID_DATE")
        void garbageString_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseDateParam("abc"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }
    }

    @Nested
    @DisplayName("validateRange()")
    class ValidateRange {

        @Test
        @DisplayName("null -> ApiException INVALID_DATE")
        void nullDate_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.validateRange(null))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("đúng mốc dưới MIN_ALLOWED_DATE (2020-01-01) -> hợp lệ, không ném lỗi")
        void exactlyMinAllowedDate_isValid() {
            assertThatCodeDoesNotThrow(() -> DateUtils.validateRange(DateUtils.MIN_ALLOWED_DATE));
        }

        @Test
        @DisplayName("trước MIN_ALLOWED_DATE 1 ngày (2019-12-31) -> ApiException INVALID_DATE")
        void oneDayBeforeMinAllowedDate_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.validateRange(DateUtils.MIN_ALLOWED_DATE.minusDays(1)))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("hôm nay -> hợp lệ")
        void today_isValid() {
            assertThatCodeDoesNotThrow(() -> DateUtils.validateRange(DateUtils.today()));
        }

        @Test
        @DisplayName("hôm nay + 1 ngày (mốc trên cùng cho phép) -> hợp lệ")
        void tomorrow_isValid() {
            assertThatCodeDoesNotThrow(() -> DateUtils.validateRange(DateUtils.today().plusDays(1)));
        }

        @Test
        @DisplayName("hôm nay + 2 ngày (vượt mốc cho phép) -> ApiException INVALID_DATE")
        void twoDaysAhead_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.validateRange(DateUtils.today().plusDays(2)))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        private void assertThatCodeDoesNotThrow(Runnable runnable) {
            org.assertj.core.api.Assertions.assertThatCode(runnable::run).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("parseAndValidate() — parse + validate gộp")
    class ParseAndValidate {

        @Test
        @DisplayName("chuỗi hợp lệ, trong phạm vi -> trả đúng LocalDate")
        void validAndInRange_returnsParsedDate() {
            assertThat(DateUtils.parseAndValidate("2024-05-20")).isEqualTo(LocalDate.of(2024, 5, 20));
        }

        @Test
        @DisplayName("sai định dạng -> ApiException INVALID_DATE (fail ở bước parse, trước khi validate range)")
        void invalidFormat_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseAndValidate("not-a-date"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("đúng định dạng nhưng ngoài phạm vi (trước 2020-01-01) -> ApiException INVALID_DATE")
        void validFormatButOutOfRange_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseAndValidate("2019-01-01"))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }

        @Test
        @DisplayName("đúng định dạng nhưng quá xa trong tương lai -> ApiException INVALID_DATE")
        void validFormatButTooFarInFuture_throwsInvalidDate() {
            assertThatThrownBy(() -> DateUtils.parseAndValidate(DateUtils.today().plusDays(30).toString()))
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_DATE);
        }
    }
}
