-- ============================================================
-- V20: Khuyến mãi "giảm giá lần nạp đầu gói MONTHLY" (admin bật/tắt) + lưu giá gốc/mã KM trên đơn
-- ============================================================

-- 1 dòng = 1 chương trình khuyến mãi. code là khóa cố định do code quy định (không sinh động).
-- updated_at là giờ VN naive (giống billing), updated_by = admin cập nhật gần nhất.
CREATE TABLE promotions (
    code              VARCHAR(50)  PRIMARY KEY,
    enabled           BOOLEAN      NOT NULL DEFAULT FALSE,
    discount_percent  INT          NOT NULL,
    updated_at        TIMESTAMP,
    updated_by        UUID,
    CONSTRAINT chk_promotions_discount_percent CHECK (discount_percent BETWEEN 1 AND 90)
);

-- Mặc định TẮT: admin bật khi sẵn sàng.
INSERT INTO promotions (code, enabled, discount_percent) VALUES ('FIRST_PURCHASE_MONTHLY', FALSE, 50);

-- Đơn cũ không có 2 cột này (NULL) → coi original_amount = amount.
ALTER TABLE payment_orders
    ADD COLUMN original_amount BIGINT      NULL,
    ADD COLUMN promo_code      VARCHAR(50) NULL;
