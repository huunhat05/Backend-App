package com.snaf.snaf_app.shared.infrastructure.storage.impl;

import com.snaf.snaf_app.shared.infrastructure.storage.ImageStorageService;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

/**
 * Lưu ảnh món ăn trên Cloudflare R2 (S3-compatible, region "auto", path-style bucket).
 * Thiếu bất kỳ config nào (account/access key/secret/bucket) → DISABLED: log 1 lần lúc khởi
 * động, mọi method upload/promote trả null, presignGet trả null — KHÔNG làm app fail boot
 * hay fail luồng nghiệp vụ chỉ vì thiếu R2.
 *
 * Object tạm (prefix "tmp/") được dọn bằng lifecycle rule cấu hình trên bucket R2 (ngoài code
 * này) — xem setup/.env.example.
 */
@Slf4j
@Service
public class R2ImageStorageService implements ImageStorageService {

    @Value("${app.storage.r2.account-id:}")
    private String accountId;

    @Value("${app.storage.r2.access-key-id:}")
    private String accessKeyId;

    @Value("${app.storage.r2.secret-access-key:}")
    private String secretAccessKey;

    @Value("${app.storage.r2.bucket:}")
    private String bucket;

    @Value("${app.storage.r2.presign-ttl-minutes:60}")
    private long presignTtlMinutes;

    private static final Region REGION = Region.of("auto");

    private volatile boolean enabled;
    private S3Client s3Client;
    private S3Presigner presigner;

    @PostConstruct
    void init() {
        enabled = StringUtils.hasText(accountId) && StringUtils.hasText(accessKeyId)
                && StringUtils.hasText(secretAccessKey) && StringUtils.hasText(bucket);
        if (!enabled) {
            log.warn("Cloudflare R2 chưa được cấu hình đủ (account/access key/secret/bucket) — " +
                    "tính năng lưu ảnh món ăn bị tắt (imageKey/imageUrl sẽ luôn null).");
            return;
        }
        URI endpoint = URI.create("https://" + accountId + ".r2.cloudflarestorage.com");
        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(accessKeyId, secretAccessKey));

        // Mặc định AWS SDK: socket timeout 30s + tự retry 3 lần → 1 lần R2 treo có thể giữ
        // request /meals/analyze 60-120s (app timeout 75s). Đặt trần rõ ràng cho mỗi lần gọi.
        s3Client = S3Client.builder()
                .region(REGION)
                .endpointOverride(endpoint)
                .credentialsProvider(credentials)
                .forcePathStyle(true)
                .overrideConfiguration(o -> o
                        .apiCallAttemptTimeout(Duration.ofSeconds(6))
                        .apiCallTimeout(Duration.ofSeconds(12))
                        .retryStrategy(b -> b.maxAttempts(2)))
                .build();

        presigner = S3Presigner.builder()
                .region(REGION)
                .endpointOverride(endpoint)
                .credentialsProvider(credentials)
                .build();

        log.info("Cloudflare R2 storage đã bật (bucket={})", bucket);
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String uploadTemp(UUID accountIdOwner, byte[] bytes, String contentType) {
        if (!enabled) {
            return null;
        }
        String key = "tmp/" + accountIdOwner + "/" + UUID.randomUUID() + extensionOf(contentType);
        try {
            s3Client.putObject(PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .contentType(contentType)
                    .build(), RequestBody.fromBytes(bytes));
            return key;
        } catch (Exception ex) {
            log.warn("Upload ảnh tạm lên R2 thất bại: {}", ex.toString());
            return null;
        }
    }

    @Override
    public String promoteToMeal(UUID accountIdOwner, String tmpKey) {
        return promote(accountIdOwner, tmpKey, "meals", true);
    }

    @Override
    public String promote(UUID accountIdOwner, String tmpKey, String folder) {
        return promote(accountIdOwner, tmpKey, folder, false);
    }

    private String promote(UUID accountIdOwner, String tmpKey, String folder, boolean deferMealCleanup) {
        if (!enabled || !StringUtils.hasText(tmpKey)) {
            return null;
        }
        String ext = tmpKey.contains(".") ? tmpKey.substring(tmpKey.lastIndexOf('.')) : "";
        String newKey = folder + "/" + accountIdOwner + "/" + UUID.randomUUID() + ext;
        try {
            s3Client.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(bucket)
                    .sourceKey(tmpKey)
                    .destinationBucket(bucket)
                    .destinationKey(newKey)
                    .build());
        } catch (Exception ex) {
            log.warn("Copy ảnh từ {} sang {} trên R2 thất bại: {}", tmpKey, newKey, ex.toString());
            return null;
        }
        if (deferMealCleanup && TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            // Preserve the uploaded input until the meal AND replay snapshot have committed.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete(tmpKey);
                }

                @Override
                public void afterCompletion(int status) {
                    if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                        // Best effort; delete logs storage failures. Keep tmpKey available for retry.
                        delete(newKey);
                    }
                }
            });
        } else {
            delete(tmpKey);
        }
        return newKey;
    }

    @Override
    public String presignGet(String key) {
        if (!enabled || !StringUtils.hasText(key)) {
            return null;
        }
        try {
            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(presignTtlMinutes))
                    .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build())
                    .build();
            return presigner.presignGetObject(presignRequest).url().toString();
        } catch (Exception ex) {
            log.warn("Presign GET R2 thất bại cho key={}: {}", key, ex.toString());
            return null;
        }
    }

    @Override
    public void delete(String key) {
        if (!enabled || !StringUtils.hasText(key)) {
            return;
        }
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (Exception ex) {
            log.warn("Xóa object R2 key={} thất bại: {}", key, ex.toString());
        }
    }

    private static String extensionOf(String contentType) {
        if (contentType == null) {
            return "";
        }
        return switch (contentType) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> "";
        };
    }
}
