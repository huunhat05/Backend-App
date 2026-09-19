-- ============================================================
-- V7: Nhật ký sử dụng AI (ai_usage_logs) — theo dõi token/chi phí Gemini
-- ============================================================

-- id/created_at/updated_at do app gán (Hibernate BaseEntity: UUID v7 client-side +
-- auditing), giống các bảng trước — không cần DEFAULT ở DB.
-- Mỗi lần GeminiFoodAnalysisService#analyze đi qua validation + daily-limit thì ghi
-- đúng 1 dòng (kể cả cache hit — cache hit không tốn tiền Gemini nên token/cost = 0).
CREATE TABLE ai_usage_logs (
    id              UUID            PRIMARY KEY,
    account_id      UUID            NOT NULL,
    feature         VARCHAR(30)     NOT NULL
                        CONSTRAINT chk_ai_usage_logs_feature
                        CHECK (feature IN ('FOOD_ANALYSIS')),
    model           VARCHAR(60),
    status          VARCHAR(20)     NOT NULL
                        CONSTRAINT chk_ai_usage_logs_status
                        CHECK (status IN ('SUCCESS', 'NO_FOOD', 'FAILED', 'CACHE_HIT')),
    prompt_tokens   INT             NOT NULL DEFAULT 0,
    cached_tokens   INT             NOT NULL DEFAULT 0,
    output_tokens   INT             NOT NULL DEFAULT 0,
    thinking_tokens INT             NOT NULL DEFAULT 0,
    total_tokens    INT             NOT NULL DEFAULT 0,
    -- Snapshot chi phí tại thời điểm gọi (theo app.gemini.pricing lúc đó) — đổi giá sau
    -- này KHÔNG viết lại lịch sử. Quy đổi sang VNĐ tính lúc đọc (usd-to-vnd hiện tại).
    cost_usd        NUMERIC(14,8)   NOT NULL DEFAULT 0,
    latency_ms      INT,
    has_note        BOOLEAN         NOT NULL DEFAULT FALSE,
    error_code      VARCHAR(50),
    created_at      TIMESTAMP       NOT NULL,
    updated_at      TIMESTAMP,
    CONSTRAINT fk_ai_usage_logs_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

-- Admin: liệt kê log của 1 account trong khoảng ngày, mới nhất trước (GET .../logs)
CREATE INDEX idx_ai_usage_logs_account_created ON ai_usage_logs (account_id, created_at);

-- Admin: summary/daily/users aggregate theo khoảng thời gian toàn hệ thống
CREATE INDEX idx_ai_usage_logs_created ON ai_usage_logs (created_at);
