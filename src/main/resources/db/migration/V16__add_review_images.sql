-- ============================================================
-- V16: Ảnh đính kèm đánh giá app
-- ============================================================

-- Key R2 (reviews/{accountId}/{uuid}.ext), giữ thứ tự, tối đa 3 (app kiểm tra). Review cũ = mảng rỗng.
ALTER TABLE app_reviews
    ADD COLUMN image_keys TEXT[] NOT NULL DEFAULT '{}';
