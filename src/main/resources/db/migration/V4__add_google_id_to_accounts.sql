-- ============================================================
-- V4: Sign in with Google — liên kết account với Google account
-- ============================================================

ALTER TABLE accounts
    ADD COLUMN google_id VARCHAR(255);

-- Không dùng UNIQUE constraint thường: NULL không xung đột với NULL trong Postgres
-- nên account thường (chưa liên kết Google) vẫn không bị chặn lẫn nhau, nhưng để
-- rõ ràng và chống trùng google_id khi có giá trị, tạo unique index (NULL bỏ qua mặc định).
CREATE UNIQUE INDEX uq_accounts_google_id ON accounts (google_id) WHERE google_id IS NOT NULL;
