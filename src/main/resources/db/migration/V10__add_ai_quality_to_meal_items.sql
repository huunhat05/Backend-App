-- ============================================================
-- V10: Lưu điểm chất lượng (QUALITY) do AI chấm theo từng món (0-15) — dùng chấm điểm lại
-- bữa đã lưu bằng công thức LAI (xem MealScoreCalculator). NULL = không có (món tạo thủ công,
-- hoặc cache cũ trước khi có field quality) -> chấm theo rule từ flags của món đó.
-- ============================================================
ALTER TABLE meal_items ADD COLUMN ai_quality SMALLINT
    CONSTRAINT chk_meal_items_ai_quality CHECK (ai_quality BETWEEN 0 AND 15);
