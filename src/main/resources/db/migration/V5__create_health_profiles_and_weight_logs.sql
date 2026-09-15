-- ============================================================
-- V5: Hồ sơ sức khỏe (health_profiles) + nhật ký cân nặng (weight_logs)
-- ============================================================

-- id/created_at/updated_at do app gán (Hibernate BaseEntity: UUID v7 client-side +
-- auditing), giống accounts ở V1 — không cần DEFAULT ở DB.
CREATE TABLE health_profiles (
    id                  UUID            PRIMARY KEY,
    account_id          UUID            NOT NULL UNIQUE,
    height_cm           NUMERIC(5,1),
    weight_kg           NUMERIC(5,1),
    activity_level      VARCHAR(20)
                            CONSTRAINT chk_health_profiles_activity_level
                            CHECK (activity_level IN ('SEDENTARY', 'LIGHT', 'MODERATE', 'ACTIVE', 'VERY_ACTIVE')),
    goal                VARCHAR(10)
                            CONSTRAINT chk_health_profiles_goal
                            CHECK (goal IN ('LOSE', 'MAINTAIN', 'GAIN')),
    target_weight_kg    NUMERIC(5,1),
    created_at          TIMESTAMP       NOT NULL,
    updated_at          TIMESTAMP,
    CONSTRAINT fk_health_profiles_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

CREATE TABLE weight_logs (
    id          UUID            PRIMARY KEY,
    account_id  UUID            NOT NULL,
    log_date    DATE            NOT NULL,
    weight_kg   NUMERIC(5,1)    NOT NULL,
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_weight_logs_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE,
    -- Mỗi account chỉ 1 dòng cân nặng / ngày — upsert theo cặp này (PUT /weights/{date})
    CONSTRAINT uq_weight_logs_account_date UNIQUE (account_id, log_date)
);

-- Tra cứu log mới nhất của 1 account (ORDER BY log_date DESC) và join theo account_id
CREATE INDEX idx_weight_logs_account_id ON weight_logs (account_id);
