-- ============================================================
-- V14: Đánh giá app (app_reviews)
-- ============================================================

-- 1 account = 1 đánh giá (giống store): đánh giá lại thì ghi đè, updated_at đổi.
-- id/created_at/updated_at do app gán (BaseEntity).
CREATE TABLE app_reviews (
    id           UUID            PRIMARY KEY,
    account_id   UUID            NOT NULL,
    rating       SMALLINT        NOT NULL
                     CONSTRAINT chk_app_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    comment      VARCHAR(1000),
    app_version  VARCHAR(30),
    platform     VARCHAR(20),
    created_at   TIMESTAMP       NOT NULL,
    updated_at   TIMESTAMP,
    CONSTRAINT uq_app_reviews_account UNIQUE (account_id),
    CONSTRAINT fk_app_reviews_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

-- Admin lọc theo số sao, mới nhất trước.
CREATE INDEX idx_app_reviews_rating_updated ON app_reviews (rating, updated_at DESC);
CREATE INDEX idx_app_reviews_updated ON app_reviews (updated_at DESC);
