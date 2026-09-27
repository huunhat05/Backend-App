-- ============================================================
-- V8: Lịch sử chat AI Coach (coach_messages) + mở rộng ai_usage_logs.feature
-- ============================================================

-- id/created_at/updated_at do app gán (Hibernate BaseEntity), giống các bảng trước.
-- createdAt là mốc sắp xếp/cursor phân trang cho GET /coach/messages (xem CoachServiceImpl).
CREATE TABLE coach_messages (
    id          UUID            PRIMARY KEY,
    account_id  UUID            NOT NULL,
    role        VARCHAR(10)     NOT NULL
                    CONSTRAINT chk_coach_messages_role
                    CHECK (role IN ('USER', 'ASSISTANT')),
    content     TEXT            NOT NULL,
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_coach_messages_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

-- GET /coach/messages phân trang cursor theo created_at DESC trong phạm vi 1 account.
CREATE INDEX idx_coach_messages_account_created ON coach_messages (account_id, created_at DESC);

-- Mở rộng CHECK constraint feature của V7 để thêm 2 tính năng AI mới (gợi ý món, AI Coach).
ALTER TABLE ai_usage_logs DROP CONSTRAINT chk_ai_usage_logs_feature;
ALTER TABLE ai_usage_logs ADD CONSTRAINT chk_ai_usage_logs_feature
    CHECK (feature IN ('FOOD_ANALYSIS', 'MEAL_SUGGESTION', 'COACH_CHAT'));
