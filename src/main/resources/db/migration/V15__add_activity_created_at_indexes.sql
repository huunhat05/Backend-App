-- ============================================================
-- V15: Index created_at cho các bảng dùng tính user hoạt động (DAU/WAU/MAU — admin dashboard)
-- ============================================================

-- AdminStatsRepository.ACTIVITY_CTE lọc theo created_at trên các bảng này; ai_usage_logs và
-- coach_messages đã có index phù hợp (V7, V8).
CREATE INDEX idx_meals_created ON meals (created_at);
CREATE INDEX idx_meal_items_created ON meal_items (created_at);
CREATE INDEX idx_weight_logs_created ON weight_logs (created_at);
