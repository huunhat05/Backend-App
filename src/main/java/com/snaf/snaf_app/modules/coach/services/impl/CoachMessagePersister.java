package com.snaf.snaf_app.modules.coach.services.impl;

import com.snaf.snaf_app.modules.coach.entity.CoachMessage;
import com.snaf.snaf_app.modules.coach.enums.CoachMessageRole;
import com.snaf.snaf_app.modules.coach.repository.CoachMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Tách riêng khỏi CoachServiceImpl để @Transactional có hiệu lực qua Spring proxy khi gọi từ
 * cùng package (self-invocation không qua proxy sẽ KHÔNG transactional) — 2 INSERT (user +
 * assistant) PHẢI cùng 1 transaction, chỉ gọi SAU KHI Gemini trả lời thành công (xem contract
 * mục 3: "Chỉ lưu cả 2 tin nhắn khi AI trả lời thành công"). Gọi SAU lúc gọi Gemini (không
 * trong transaction) để không giữ connection DB trong lúc chờ HTTP call chậm.
 */
@Component
@RequiredArgsConstructor
public class CoachMessagePersister {

    private final CoachMessageRepository coachMessageRepository;

    @Transactional
    public CoachMessage[] save(UUID accountId, String userContent, String assistantContent) {
        CoachMessage user = coachMessageRepository.save(CoachMessage.builder()
                .accountId(accountId)
                .role(CoachMessageRole.USER)
                .content(userContent)
                .build());
        CoachMessage assistant = coachMessageRepository.save(CoachMessage.builder()
                .accountId(accountId)
                .role(CoachMessageRole.ASSISTANT)
                .content(assistantContent)
                .build());
        return new CoachMessage[]{user, assistant};
    }
}
