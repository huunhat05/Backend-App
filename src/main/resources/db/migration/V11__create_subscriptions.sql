-- ============================================================
-- V11: Gói Pro (subscriptions)
-- ============================================================

-- 1 dòng = 1 lần được cấp Pro (admin cấp / thanh toán). Không có dòng nào còn hạn
-- → tài khoản là FREE. Gia hạn = thêm dòng mới (giữ lịch sử, không ghi đè).
-- id/created_at/updated_at do app gán (Hibernate BaseEntity), giống các bảng trước.
CREATE TABLE subscriptions (
    id          UUID            PRIMARY KEY,
    account_id  UUID            NOT NULL,
    plan        VARCHAR(20)     NOT NULL
                    CONSTRAINT chk_subscriptions_plan CHECK (plan IN ('PRO')),
    source      VARCHAR(20)     NOT NULL
                    CONSTRAINT chk_subscriptions_source CHECK (source IN ('ADMIN', 'PAYMENT')),
    starts_at   TIMESTAMP       NOT NULL,
    expires_at  TIMESTAMP       NOT NULL,
    revoked_at  TIMESTAMP,
    note        VARCHAR(255),
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_subscriptions_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

-- Tra gói hiện tại: account_id + expires_at mới nhất.
CREATE INDEX idx_subscriptions_account_expires ON subscriptions (account_id, expires_at DESC);
