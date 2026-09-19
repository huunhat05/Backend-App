package com.snaf.snaf_app.modules.aiusage.services;

import com.snaf.snaf_app.modules.aiusage.dto.AiUsageRecordCommand;

/**
 * Ghi nhận 1 dòng ai_usage_logs cho mỗi lần gọi phân tích ảnh đã đi qua validation +
 * daily-limit. Việc ghi nhận KHÔNG BAO GIỜ được làm hỏng/chậm request của user — implementation
 * chạy nền (@Async) và tự nuốt lỗi (log.warn), xem AiUsageRecordServiceImpl.
 */
public interface AiUsageRecordService {

    void record(AiUsageRecordCommand command);
}
