-- ============================================================
-- V18: Nhật ký uống nước theo ngày (water_logs)
-- ============================================================

-- id/created_at/updated_at do app gán (BaseEntity), giống weight_logs ở V5.
CREATE TABLE water_logs (
    id          UUID            PRIMARY KEY,
    account_id  UUID            NOT NULL,
    log_date    DATE            NOT NULL,
    glasses     SMALLINT        NOT NULL,
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_water_logs_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE,
    CONSTRAINT chk_water_logs_glasses CHECK (glasses BETWEEN 0 AND 20),
    -- Mỗi account chỉ 1 dòng / ngày — upsert theo cặp này (PUT /water/{date}).
    -- Unique này cũng là index cho lookup (account_id, log_date) của GET /home.
    CONSTRAINT uq_water_logs_account_date UNIQUE (account_id, log_date)
);
