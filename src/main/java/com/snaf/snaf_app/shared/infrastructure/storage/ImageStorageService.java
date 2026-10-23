package com.snaf.snaf_app.shared.infrastructure.storage;

import java.util.UUID;

/**
 * Lưu trữ ảnh (Cloudflare R2, S3-compatible). Nếu thiếu cấu hình R2 → service ở trạng thái
 * DISABLED: mọi method upload/promote trả về null (no-op), presignGet trả về null — KHÔNG
 * bao giờ làm app khởi động thất bại hay làm fail luồng nghiệp vụ chỉ vì thiếu R2.
 */
public interface ImageStorageService {

    /** true nếu đã cấu hình đủ R2 (account/access key/secret/bucket). */
    boolean isEnabled();

    /**
     * Upload ảnh tạm (trước khi biết meal có được tạo hay không) — key dạng
     * {@code tmp/{accountId}/{uuid}.{ext}}. Trả về null nếu storage disabled hoặc upload lỗi.
     */
    String uploadTemp(UUID accountId, byte[] bytes, String contentType);

    /**
     * Copy object tạm sang vị trí chính thức của 1 meal — key dạng
     * {@code meals/{accountId}/{uuid}.{ext}} — rồi xóa object tạm. Trả về null (best-effort,
     * log warn) nếu storage disabled hoặc copy lỗi; KHÔNG ném exception.
     */
    String promoteToMeal(UUID accountId, String tmpKey);

    /**
     * Như {@link #promoteToMeal} nhưng đích là {@code {folder}/{accountId}/{uuid}.{ext}} (vd "reviews").
     * Trả về null (log warn) nếu storage disabled hoặc copy lỗi; KHÔNG ném exception.
     */
    String promote(UUID accountId, String tmpKey, String folder);

    /** URL GET có chữ ký, hết hạn sau presign-ttl-minutes. Null nếu disabled hoặc key null/blank. */
    String presignGet(String key);

    /** Xóa object — best-effort, không ném exception khi lỗi. */
    void delete(String key);
}
