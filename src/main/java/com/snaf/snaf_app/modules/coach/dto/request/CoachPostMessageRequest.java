package com.snaf.snaf_app.modules.coach.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body POST /coach/messages. Độ dài (1–1000 ký tự SAU TRIM) được validate thủ công trong
 * service (→ 400 coach_message_invalid) — KHÔNG dùng @Size vì phải trim trước khi đếm.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CoachPostMessageRequest {

    @NotBlank(message = "Tin nhắn không được để trống")
    private String content;
}
