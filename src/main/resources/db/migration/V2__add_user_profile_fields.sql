-- ============================================================
-- V2: Thêm thông tin hồ sơ người dùng vào bảng accounts
-- ============================================================

ALTER TABLE accounts
    ADD COLUMN full_name VARCHAR(100)  NOT NULL DEFAULT '',
    ADD COLUMN dob       DATE          NOT NULL DEFAULT '1900-01-01',
    ADD COLUMN gender    VARCHAR(10)   NOT NULL DEFAULT 'OTHER'
        CONSTRAINT chk_accounts_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER'));

-- Xóa DEFAULT tạm sau khi migration chạy xong (DEFAULT chỉ cần để ALTER không fail
-- với các row cũ đang có NOT NULL; row mới sẽ luôn có giá trị từ application).
ALTER TABLE accounts
    ALTER COLUMN full_name DROP DEFAULT,
    ALTER COLUMN dob       DROP DEFAULT,
    ALTER COLUMN gender    DROP DEFAULT;
