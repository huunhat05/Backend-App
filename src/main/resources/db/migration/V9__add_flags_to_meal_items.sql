-- ============================================================
-- V9: Lưu nhãn dinh dưỡng (FoodFlag) của AI theo từng món — để chấm điểm lại
-- bữa đã lưu (MealResponse.score). Dạng CSV tên enum, vd 'VEGETABLES,FRIED'; NULL = không có.
-- Lưu theo món (không theo meal) để xóa món thì nhãn của món đó mất theo.
-- ============================================================
ALTER TABLE meal_items ADD COLUMN flags VARCHAR(200);
