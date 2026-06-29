package com.snaf.snaf_app.shared.infrastructure.flagsmith;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Service lấy feature flags từ Flagsmith với background refresh định kỳ.
 *
 * Kiến trúc:
 * - {@link #refreshFlags()} được Spring Scheduler gọi mỗi {@code app.flagsmith.refresh-interval-ms}
 *   (mặc định 30 s) và được {@link #warmUpOnReady()} gọi ngay khi app khởi động xong.
 * - {@link #getFlags()} chỉ đọc từ RAM ({@code volatile snapshot}) — không bao giờ gọi network
 *   trong luồng xử lý request.
 * - Timeout HTTP do {@code FlagsmithConfig} cấu hình (connect 2 s, read 2 s).
 *
 * Chiến lược fail-safe:
 * - Env key trống hoặc API/parse lỗi → giữ nguyên last-good snapshot (hoặc map rỗng nếu
 *   chưa có lần fetch nào thành công).
 * - App không bao giờ bị down vì Flagsmith không đạt được.
 * - Worst-case propagation: refresh-interval + CDN max-age = 30 s + 15 s = 45 s.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlagsmithService {

    private final RestClient flagsmithRestClient;
    private final ObjectMapper objectMapper;

    @Value("${app.flagsmith.environment-key:}")
    private String environmentKey;

    // ──────────────────────────────────────────────────────────────────────────
    // In-memory snapshot: immutable record, volatile write để visibility giữa threads.
    // Scheduler là single-threaded (Spring default) nên không có race condition khi ghi.
    // ──────────────────────────────────────────────────────────────────────────
    private volatile CacheSnapshot snapshot = null;

    private record CacheSnapshot(Map<String, FlagEntry> flags) {}

    record FlagEntry(boolean enabled, String value) {}

    // ──────────────────────────────────────────────────────────────────────────
    // Warm-up & background refresh
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Eager warm-up ngay khi toàn bộ Spring context sẵn sàng.
     * Tách thành method riêng thay vì ghép annotation với {@link #refreshFlags()} để
     * tránh ambiguity giữa ScheduledAnnotationBeanPostProcessor và EventListenerMethodProcessor.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmUpOnReady() {
        log.info("FlagsmithService: warm-up cache on startup");
        refreshFlags();
    }

    /**
     * Background refresh chạy định kỳ.
     * fixedDelay: đợi N ms SAU khi lần chạy trước hoàn tất — tránh tích lũy request khi
     * Flagsmith chậm. Lần đầu sẽ chạy ngay khi scheduling được enable (không initial delay).
     */
    @Scheduled(fixedDelayString = "${app.flagsmith.refresh-interval-ms:30000}")
    public void refreshFlags() {
        if (environmentKey == null || environmentKey.isBlank()) {
            log.debug("Flagsmith environment key is blank; skipping scheduled refresh");
            return;
        }

        try {
            // URI "flags/" giữ nguyên base path /api/v1/ của RestClient
            String body = flagsmithRestClient.get()
                    .uri("flags/")
                    .retrieve()
                    .body(String.class);

            Map<String, FlagEntry> parsed = parseFlags(body);
            snapshot = new CacheSnapshot(parsed);
            log.debug("Flagsmith flags refreshed: {} features loaded", parsed.size());

        } catch (Exception e) {
            // Giữ nguyên last-good snapshot, không ghi đè bằng dữ liệu rỗng
            log.warn("Flagsmith refresh failed: {}; retaining last-good snapshot (snapshot={})",
                    e.getMessage(), snapshot != null ? "present" : "empty");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // In-memory reads (không gọi network)
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Trả về map flags từ RAM.
     * Nếu snapshot chưa có (app vừa khởi động, warm-up chưa xong) → trả map rỗng.
     * Fail-safe: maintenance OFF, announcement OFF, no update — phía an toàn.
     */
    private Map<String, FlagEntry> getFlags() {
        CacheSnapshot current = snapshot;
        return current != null ? current.flags() : Collections.emptyMap();
    }

    /**
     * Deserialize feature_state_value (JSON string lồng nhau) thành DTO chỉ định.
     * Trả về null nếu feature không tồn tại, value là null, hoặc parse thất bại.
     */
    public <T> T getValue(String featureName, Class<T> type) {
        FlagEntry entry = getFlags().get(featureName);
        if (entry == null || entry.value() == null) {
            return null;
        }
        try {
            return objectMapper.readValue(entry.value(), type);
        } catch (Exception e) {
            log.warn("Failed to parse Flagsmith feature '{}' value into {}: {}",
                    featureName, type.getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Trả về trạng thái toggle Flagsmith (trường "enabled" trong mảng flags API).
     * Không liên quan đến is_enabled trong JSON value — đó là field riêng trong feature config.
     */
    public boolean isFeatureEnabled(String featureName) {
        FlagEntry entry = getFlags().get(featureName);
        return entry != null && entry.enabled();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Internal helpers
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Parse mảng JSON từ Flagsmith thành map featureName → FlagEntry.
     * Ném exception nếu body null/không phải array để caller có thể log và fail-safe.
     */
    private Map<String, FlagEntry> parseFlags(String body) throws Exception {
        JsonNode root = objectMapper.readTree(body);
        Map<String, FlagEntry> map = new HashMap<>();

        if (root != null && root.isArray()) {
            for (JsonNode node : root) {
                JsonNode featureNode = node.path("feature");
                String name = featureNode.path("name").asText(null);
                if (name == null || name.isBlank()) {
                    continue;
                }

                boolean enabled = node.path("enabled").asBoolean(false);

                // feature_state_value có thể null nếu chưa set giá trị trên Flagsmith
                JsonNode valueNode = node.path("feature_state_value");
                String value = (valueNode.isNull() || valueNode.isMissingNode())
                        ? null
                        : valueNode.asText(null);

                map.put(name, new FlagEntry(enabled, value));
            }
        }

        return Collections.unmodifiableMap(map);
    }
}
