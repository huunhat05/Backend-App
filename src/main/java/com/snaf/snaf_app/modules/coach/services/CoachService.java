package com.snaf.snaf_app.modules.coach.services;

import com.snaf.snaf_app.modules.coach.dto.response.CoachMessagesPageResponse;
import com.snaf.snaf_app.modules.coach.dto.response.CoachPostMessageResponse;

import java.util.UUID;

public interface CoachService {

    /**
     * @param before  id tin nhắn cũ nhất đang có ở client (cursor), null → trang đầu (mới nhất)
     * @param limit   1–50 (validate/clamp ở controller)
     */
    CoachMessagesPageResponse getMessages(UUID accountId, UUID before, int limit);

    /** Chỉ lưu cả 2 tin nhắn (user + assistant) khi AI trả lời thành công — xem contract mục 3. */
    CoachPostMessageResponse postMessage(UUID accountId, String rawContent);

    void deleteAll(UUID accountId);
}
