-- ============================================================
-- V19: Thêm nguồn QUICK_ADD (ghi lại món hay ăn bằng 1 chạm) vào meals.source
--      + bỏ bảng water_logs (tính năng uống nước đã gỡ, V18 đã chạy trên production).
-- ============================================================

ALTER TABLE meals DROP CONSTRAINT chk_meals_source;
ALTER TABLE meals ADD CONSTRAINT chk_meals_source
    CHECK (source IN ('MANUAL', 'AI', 'QUICK_ADD'));

DROP TABLE IF EXISTS water_logs;
