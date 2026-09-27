package com.snaf.snaf_app.modules.coach.controller;

import com.snaf.snaf_app.modules.coach.dto.request.CoachPostMessageRequest;
import com.snaf.snaf_app.modules.coach.dto.response.CoachMessagesPageResponse;
import com.snaf.snaf_app.modules.coach.dto.response.CoachPostMessageResponse;
import com.snaf.snaf_app.modules.coach.services.CoachService;
import com.snaf.snaf_app.shared.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.UUID;

/** AI Coach (chat) — yêu cầu đăng nhập, xem contract mục 3. */
@RestController
@RequestMapping("/api/v1/coach")
@RequiredArgsConstructor
public class CoachController {

    private final CoachService coachService;

    @GetMapping("/messages")
    public ResponseEntity<ApiResponse<CoachMessagesPageResponse>> getMessages(
            @AuthenticationPrincipal UUID accountId,
            @RequestParam(value = "before", required = false) UUID before,
            @RequestParam(value = "limit", defaultValue = "30") int limit) {
        CoachMessagesPageResponse result = coachService.getMessages(accountId, before, limit);

        return ResponseEntity.ok(ApiResponse.<CoachMessagesPageResponse>builder()
                .message("Lấy lịch sử chat AI Coach thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @PostMapping("/messages")
    public ResponseEntity<ApiResponse<CoachPostMessageResponse>> postMessage(
            @AuthenticationPrincipal UUID accountId,
            @Valid @RequestBody CoachPostMessageRequest request) {
        CoachPostMessageResponse result = coachService.postMessage(accountId, request.getContent());

        return ResponseEntity.ok(ApiResponse.<CoachPostMessageResponse>builder()
                .message("Gửi tin nhắn thành công.")
                .result(result)
                .timestamp(LocalDateTime.now())
                .build());
    }

    @DeleteMapping("/messages")
    public ResponseEntity<ApiResponse<Void>> deleteAll(@AuthenticationPrincipal UUID accountId) {
        coachService.deleteAll(accountId);

        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .message("Xóa lịch sử chat AI Coach thành công.")
                .timestamp(LocalDateTime.now())
                .build());
    }
}
