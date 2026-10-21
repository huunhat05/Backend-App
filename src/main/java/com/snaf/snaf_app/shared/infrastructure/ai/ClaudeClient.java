package com.snaf.snaf_app.shared.infrastructure.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.Usage;
import com.anthropic.vertex.backends.VertexBackend;
import com.google.auth.oauth2.GoogleCredentials;
import com.snaf.snaf_app.shared.common.exception.ErrorCode;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Claude (mặc định Haiku 5.5) trên Vertex AI — model DỰ PHÒNG khi Gemini quá tải/timeout
 * (Gemini 3.x dùng quota chia sẻ toàn cầu: lúc đông trả 429 RESOURCE_EXHAUSTED hoặc treo).
 * Cùng service account GCP với Gemini (ADC: GOOGLE_APPLICATION_CREDENTIALS), không cần
 * Anthropic API key. Giống {@link GeminiClient}: client dựng lười, không bao giờ ném exception
 * ra ngoài — trả {@link GeminiCallResult} để caller ghi ai_usage_logs như Gemini.
 */
@Slf4j
@Component
public class ClaudeClient {

    /** Giới hạn ảnh của Anthropic Messages API (base64 image ≤ 5MB). */
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    @Value("${app.claude.enabled:false}")
    private boolean enabled;

    @Value("${app.gemini.project-id:}")
    private String projectId;

    @Value("${app.claude.location:global}")
    private String location;

    @Value("${app.claude.model:claude-haiku-5-5}")
    private String model;

    /** Trần cho cả lần gọi (SDK không tự retry — maxRetries=0, caller đã có Gemini làm lớp trước). */
    @Value("${app.claude.timeout-ms:15000}")
    private int timeoutMs;

    @Value("${app.claude.max-output-tokens:2000}")
    private long maxOutputTokens;

    private volatile AnthropicClient client;

    public String model() {
        return model;
    }

    /** Có cấu hình đủ để gọi (bật + có project GCP). */
    public boolean isAvailable() {
        return enabled && StringUtils.hasText(projectId);
    }

    /** 1 ảnh + 1 đoạn text → text trả về (JSON do prompt quy định). */
    public GeminiCallResult generateFromImage(String systemPrompt, byte[] image, String mimeType, String userText) {
        long startedAt = System.currentTimeMillis();
        Base64ImageSource.MediaType mediaType = toMediaType(mimeType);
        // Anthropic từ chối ảnh > 5MB (backend nhận tới 8MB) → bỏ qua thay vì chắc chắn bị 400.
        if (!isAvailable() || mediaType == null || image.length > MAX_IMAGE_BYTES) {
            return failure(startedAt, ErrorCode.AI_NOT_CONFIGURED);
        }
        try {
            MessageCreateParams params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(maxOutputTokens)
                    .system(systemPrompt)
                    .addUserMessageOfBlockParams(List.of(
                            ContentBlockParam.ofImage(Base64ImageSource.builder()
                                    .mediaType(mediaType)
                                    .data(Base64.getEncoder().encodeToString(image))
                                    .build()),
                            ContentBlockParam.ofText(userText)))
                    .build();
            Message response = client().messages().create(params);
            int latencyMs = (int) (System.currentTimeMillis() - startedAt);

            Usage u = response.usage();
            int cacheRead = u.cacheReadInputTokens().orElse(0L).intValue();
            int prompt = (int) u.inputTokens() + cacheRead + u.cacheCreationInputTokens().orElse(0L).intValue();
            int output = (int) u.outputTokens();
            String text = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining());

            boolean refused = response.stopReason().map(StopReason.REFUSAL::equals).orElse(false);
            if (refused || !StringUtils.hasText(text)) {
                log.warn("Claude không trả nội dung (stopReason={})", response.stopReason().orElse(null));
                return new GeminiCallResult(null, prompt, cacheRead, output, 0, prompt + output,
                        latencyMs, ErrorCode.AI_ANALYSIS_FAILED);
            }
            return new GeminiCallResult(text, prompt, cacheRead, output, 0, prompt + output, latencyMs, null);
        } catch (Exception ex) {
            log.error("Gọi Claude ({}) thất bại sau {}ms: {}",
                    model, System.currentTimeMillis() - startedAt, ex.toString(), ex);
            return failure(startedAt, ErrorCode.AI_ANALYSIS_FAILED);
        }
    }

    private static GeminiCallResult failure(long startedAt, ErrorCode code) {
        return new GeminiCallResult(null, 0, 0, 0, 0, 0,
                (int) (System.currentTimeMillis() - startedAt), code);
    }

    /** Claude nhận JPEG/PNG/GIF/WEBP — khớp sniffMimeType của luồng phân tích ảnh. */
    private static Base64ImageSource.MediaType toMediaType(String mimeType) {
        if (mimeType == null) {
            return null;
        }
        return switch (mimeType) {
            case "image/jpeg" -> Base64ImageSource.MediaType.IMAGE_JPEG;
            case "image/png" -> Base64ImageSource.MediaType.IMAGE_PNG;
            case "image/gif" -> Base64ImageSource.MediaType.IMAGE_GIF;
            case "image/webp" -> Base64ImageSource.MediaType.IMAGE_WEBP;
            default -> null;
        };
    }

    private AnthropicClient client() throws Exception {
        AnthropicClient c = client;
        if (c != null) {
            return c;
        }
        synchronized (this) {
            if (client == null) {
                GoogleCredentials credentials = GoogleCredentials.getApplicationDefault()
                        .createScoped("https://www.googleapis.com/auth/cloud-platform");
                client = AnthropicOkHttpClient.builder()
                        .backend(VertexBackend.builder()
                                .googleCredentials(credentials)
                                .region(location)
                                .project(projectId)
                                .build())
                        .timeout(Duration.ofMillis(timeoutMs))
                        .maxRetries(0)
                        .build();
            }
            return client;
        }
    }

    @PreDestroy
    void close() {
        AnthropicClient c = client;
        if (c != null) {
            c.close();
        }
    }
}
