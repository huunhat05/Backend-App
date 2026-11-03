-- Attribution khi ĐĂNG NHẬP (account cũ chưa có chiến dịch bấm link rồi login).
-- acq_via_login = true: attribution đến từ lúc login, không phải lúc tạo account
--   → không tính là "đăng ký" mà tính là "returning user".
-- acq_attributed_at: thời điểm gán chiến dịch (UTC naive, giống created_at).
ALTER TABLE accounts
    ADD COLUMN acq_via_login     BOOLEAN   NOT NULL DEFAULT FALSE,
    ADD COLUMN acq_attributed_at TIMESTAMP NULL;

CREATE INDEX idx_accounts_acq_attributed ON accounts (acq_campaign_id, acq_attributed_at)
    WHERE acq_campaign_id IS NOT NULL;
