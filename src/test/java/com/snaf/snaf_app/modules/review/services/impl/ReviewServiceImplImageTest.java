package com.snaf.snaf_app.modules.review.services.impl;

import com.snaf.snaf_app.modules.auth.entity.Account;
import com.snaf.snaf_app.modules.auth.repository.AccountRepository;
import com.snaf.snaf_app.modules.review.dto.request.SubmitReviewRequest;
import com.snaf.snaf_app.modules.review.dto.response.ReviewImage;
import com.snaf.snaf_app.modules.review.dto.response.ReviewResponse;
import com.snaf.snaf_app.modules.review.entity.AppReview;
import com.snaf.snaf_app.modules.review.repository.AppReviewRepository;
import com.snaf.snaf_app.shared.common.exception.ApiException;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import com.snaf.snaf_app.shared.infrastructure.caches.helpers.AiDailyQuota;
import com.snaf.snaf_app.shared.infrastructure.storage.ImageStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test phần ảnh đính kèm của ReviewServiceImpl: upload (validate + hạn mức) và submit
 * (ownership, null vs [], promote, xóa sau commit). Storage/Redis bị mock.
 */
@ExtendWith(MockitoExtension.class)
class ReviewServiceImplImageTest {

    @Mock private AppReviewRepository reviewRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private ImageStorageService imageStorageService;
    @Mock private AiDailyQuota aiDailyQuota;

    @InjectMocks
    private ReviewServiceImpl reviewService;

    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final String TMP = "tmp/" + ACCOUNT_ID + "/";
    private static final String REV = "reviews/" + ACCOUNT_ID + "/";

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("image", "a.jpg", "image/jpeg", bytes);
    }

    private AppReview review(List<String> keys) {
        return AppReview.builder().accountId(ACCOUNT_ID).rating((short) 4).imageKeys(new ArrayList<>(keys)).build();
    }

    private SubmitReviewRequest request(List<String> keys) {
        SubmitReviewRequest r = new SubmitReviewRequest();
        r.setRating(5);
        r.setImageKeys(keys);
        return r;
    }

    private void stubFind(AppReview existing) {
        when(accountRepository.findByIdForUpdate(ACCOUNT_ID)).thenReturn(Optional.of(new Account()));
        when(reviewRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.ofNullable(existing));
    }

    private void stubSubmit(AppReview existing) {
        stubFind(existing);
        when(reviewRepository.saveAndFlush(any(AppReview.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Nested
    @DisplayName("uploadImage")
    class Upload {

        @Test
        @DisplayName("ảnh JPEG hợp lệ → upload tạm, trả key + url")
        void ok() {
            when(imageStorageService.isEnabled()).thenReturn(true);
            when(aiDailyQuota.checkAndIncrement(anyString(), eq(20L), eq(ErrorCode.REVIEW_IMAGE_LIMIT_EXCEEDED))).thenReturn(1L);
            when(imageStorageService.uploadTemp(ACCOUNT_ID, JPEG, "image/jpeg")).thenReturn(TMP + "x.jpg");
            when(imageStorageService.presignGet(TMP + "x.jpg")).thenReturn("https://signed");

            ReviewImage result = reviewService.uploadImage(ACCOUNT_ID, file(JPEG));

            assertThat(result.getKey()).isEqualTo(TMP + "x.jpg");
            assertThat(result.getUrl()).isEqualTo("https://signed");
        }

        @Test
        @DisplayName("file rỗng / sai magic bytes / quá 5MB / thiếu part → INVALID_IMAGE, không đụng storage")
        void invalid() {
            byte[] text = "not an image at all".getBytes();
            byte[] big = new byte[5 * 1024 * 1024 + 1];
            for (byte[] b : new byte[][]{new byte[0], text, big}) {
                assertThatThrownBy(() -> reviewService.uploadImage(ACCOUNT_ID, file(b)))
                        .isInstanceOfSatisfying(ApiException.class,
                                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE));
            }
            assertThatThrownBy(() -> reviewService.uploadImage(ACCOUNT_ID, null))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE));
            verifyNoInteractions(imageStorageService, aiDailyQuota);
        }

        @Test
        @DisplayName("storage tắt → IMAGE_STORAGE_UNAVAILABLE, không trừ lượt")
        void storageDisabled() {
            when(imageStorageService.isEnabled()).thenReturn(false);

            assertThatThrownBy(() -> reviewService.uploadImage(ACCOUNT_ID, file(JPEG)))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IMAGE_STORAGE_UNAVAILABLE));
            verifyNoInteractions(aiDailyQuota);
        }

        @Test
        @DisplayName("upload trả null → IMAGE_STORAGE_UNAVAILABLE và hoàn lại lượt")
        void uploadFails() {
            when(imageStorageService.isEnabled()).thenReturn(true);
            when(imageStorageService.uploadTemp(any(), any(), anyString())).thenReturn(null);

            assertThatThrownBy(() -> reviewService.uploadImage(ACCOUNT_ID, file(JPEG)))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IMAGE_STORAGE_UNAVAILABLE));
            verify(aiDailyQuota).release(anyString());
        }

        @Test
        @DisplayName("quá 20 ảnh/ngày → REVIEW_IMAGE_LIMIT_EXCEEDED, không upload")
        void limit() {
            when(imageStorageService.isEnabled()).thenReturn(true);
            when(aiDailyQuota.checkAndIncrement(anyString(), anyLong(), any()))
                    .thenThrow(new ApiException(ErrorCode.REVIEW_IMAGE_LIMIT_EXCEEDED));

            assertThatThrownBy(() -> reviewService.uploadImage(ACCOUNT_ID, file(JPEG)))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REVIEW_IMAGE_LIMIT_EXCEEDED));
            verify(imageStorageService, never()).uploadTemp(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("submit - imageKeys")
    class Submit {

        @Test
        @DisplayName("imageKeys = null → giữ nguyên ảnh cũ, không xóa gì")
        void nullKeepsExisting() {
            stubSubmit(review(List.of(REV + "a.jpg")));

            ReviewResponse res = reviewService.submit(ACCOUNT_ID, request(null));

            assertThat(res.getImages()).extracting(ReviewImage::getKey).containsExactly(REV + "a.jpg");
            verify(imageStorageService, never()).delete(anyString());
            verify(imageStorageService, never()).promote(any(), anyString(), anyString());
        }

        @Test
        @DisplayName("imageKeys = [] → xóa hết ảnh, xóa R2 ngay khi không có transaction")
        void emptyClearsAll() {
            stubSubmit(review(List.of(REV + "a.jpg", REV + "b.jpg")));

            ReviewResponse res = reviewService.submit(ACCOUNT_ID, request(List.of()));

            assertThat(res.getImages()).isEmpty();
            verify(imageStorageService).delete(REV + "a.jpg");
            verify(imageStorageService).delete(REV + "b.jpg");
        }

        @Test
        @DisplayName("key tmp được promote sang reviews/, giữ thứ tự; ảnh bị bỏ chỉ xóa SAU commit")
        void promoteAndDeleteAfterCommit() {
            stubSubmit(review(List.of(REV + "a.jpg", REV + "b.jpg")));
            when(imageStorageService.promote(ACCOUNT_ID, TMP + "n.png", "reviews")).thenReturn(REV + "new.png");
            TransactionSynchronizationManager.initSynchronization();

            ReviewResponse res = reviewService.submit(ACCOUNT_ID, request(List.of(TMP + "n.png", REV + "b.jpg")));

            assertThat(res.getImages()).extracting(ReviewImage::getKey).containsExactly(REV + "new.png", REV + "b.jpg");
            verify(imageStorageService, never()).delete(anyString());

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

            verify(imageStorageService).delete(REV + "a.jpg");
            verify(imageStorageService, never()).delete(REV + "b.jpg");
        }

        @Test
        @DisplayName("promote trả null → IMAGE_STORAGE_UNAVAILABLE, dọn ảnh đã promote, không lưu")
        void promoteFails() {
            stubFind(review(List.of(REV + "a.jpg")));
            when(imageStorageService.promote(ACCOUNT_ID, TMP + "1.jpg", "reviews")).thenReturn(REV + "p1.jpg");
            when(imageStorageService.promote(ACCOUNT_ID, TMP + "2.jpg", "reviews")).thenReturn(null);

            assertThatThrownBy(() -> reviewService.submit(ACCOUNT_ID, request(List.of(TMP + "1.jpg", TMP + "2.jpg"))))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IMAGE_STORAGE_UNAVAILABLE));
            verify(imageStorageService).delete(REV + "p1.jpg");
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("key của người khác / reviews/ không thuộc review này / trùng / quá 3 → VALIDATION_ERROR")
        void rejectsBadKeys() {
            when(accountRepository.findByIdForUpdate(ACCOUNT_ID)).thenReturn(Optional.of(new Account()));
            when(reviewRepository.findByAccountId(ACCOUNT_ID)).thenReturn(Optional.of(review(List.of(REV + "a.jpg"))));
            UUID other = UUID.randomUUID();
            List<List<String>> bad = List.of(
                    List.of("tmp/" + other + "/x.jpg"),
                    List.of("reviews/" + other + "/x.jpg"),
                    List.of(REV + "not-mine.jpg"),
                    List.of(TMP + "a.jpg", TMP + "a.jpg"),
                    List.of(TMP + "../" + other + "/x.jpg"),
                    List.of(TMP + "a.jpg", TMP + "b.jpg", TMP + "c.jpg", TMP + "d.jpg"));
            for (List<String> keys : bad) {
                assertThatThrownBy(() -> reviewService.submit(ACCOUNT_ID, request(keys)))
                        .isInstanceOfSatisfying(ApiException.class,
                                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
            }
            verify(imageStorageService, never()).promote(any(), anyString(), anyString());
            verify(reviewRepository, never()).saveAndFlush(any());
        }
    }
}
