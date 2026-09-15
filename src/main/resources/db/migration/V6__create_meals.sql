-- ============================================================
-- V6: Nhật ký bữa ăn (meals) + món ăn trong bữa (meal_items)
-- ============================================================

-- id/created_at/updated_at do app gán, giống health_profiles ở V5.
CREATE TABLE meals (
    id          UUID            PRIMARY KEY,
    account_id  UUID            NOT NULL,
    meal_date   DATE            NOT NULL,
    meal_type   VARCHAR(10)     NOT NULL
                    CONSTRAINT chk_meals_meal_type
                    CHECK (meal_type IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    eaten_time  TIME,
    note        VARCHAR(255),
    image_url   VARCHAR(500),
    source      VARCHAR(10)     NOT NULL DEFAULT 'MANUAL'
                    CONSTRAINT chk_meals_source
                    CHECK (source IN ('MANUAL', 'AI')),
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_meals_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE,
    -- Mỗi (ngày, loại bữa) tối đa 1 meal / account — chặn race tạo trùng khi thêm món
    -- (xem MealServiceImpl#addMealItems bắt DataIntegrityViolationException).
    -- Index (account_id, meal_date) không cần tạo riêng: unique constraint này đã cover
    -- (Postgres tự tạo index cho constraint, có prefix account_id + meal_date).
    CONSTRAINT uq_meals_account_date_type UNIQUE (account_id, meal_date, meal_type)
);

CREATE TABLE meal_items (
    id          UUID            PRIMARY KEY,
    meal_id     UUID            NOT NULL,
    name        VARCHAR(150)    NOT NULL,
    quantity    NUMERIC(7,2),
    unit        VARCHAR(20),
    calories    NUMERIC(7,1)    NOT NULL,
    protein_g   NUMERIC(6,1)    NOT NULL,
    fat_g       NUMERIC(6,1)    NOT NULL,
    carbs_g     NUMERIC(6,1)    NOT NULL,
    "position"  INT             NOT NULL,
    created_at  TIMESTAMP       NOT NULL,
    updated_at  TIMESTAMP,
    CONSTRAINT fk_meal_items_meal FOREIGN KEY (meal_id)
        REFERENCES meals (id) ON DELETE CASCADE
);

CREATE INDEX idx_meal_items_meal_id ON meal_items (meal_id);
