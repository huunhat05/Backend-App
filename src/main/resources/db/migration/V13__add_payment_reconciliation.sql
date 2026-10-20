-- ============================================================
-- V13: Đối soát thanh toán — tách trạng thái DUPLICATE/OVERPAID, thêm cột xử lý tay
-- ============================================================

-- DUPLICATE: khớp đơn đã PAID trước đó (chuyển trùng) → cần hoàn tiền. Trước đây gộp vào IGNORED.
-- OVERPAID : khớp đơn, ĐÃ cấp Pro nhưng chuyển dư → cần hoàn phần dư.
ALTER TABLE payment_transactions DROP CONSTRAINT chk_payment_transactions_status;
ALTER TABLE payment_transactions ADD CONSTRAINT chk_payment_transactions_status
    CHECK (status IN ('MATCHED', 'UNMATCHED', 'UNDERPAID', 'DUPLICATE', 'OVERPAID', 'IGNORED'));

-- Kết quả admin xử lý tay. NULL = chưa xử lý. status giữ nguyên giá trị webhook phân loại để
-- còn biết vì sao giao dịch cần đối soát; resolution cho biết đã giải quyết thế nào.
--   MANUAL_MATCHED — admin gán vào đơn → đơn PAID + cấp Pro
--   REFUNDED       — admin đã chuyển trả tiền (refunded_amount VND) qua app ngân hàng
--   DISMISSED      — bỏ qua (giao dịch không liên quan app, đã xử lý ngoài hệ thống...)
ALTER TABLE payment_transactions
    ADD COLUMN resolution       VARCHAR(20)
        CONSTRAINT chk_payment_transactions_resolution
        CHECK (resolution IN ('MANUAL_MATCHED', 'REFUNDED', 'DISMISSED')),
    ADD COLUMN refunded_amount  BIGINT
        CONSTRAINT chk_payment_transactions_refunded CHECK (refunded_amount > 0),
    ADD COLUMN resolved_by      UUID,
    ADD COLUMN resolved_at      TIMESTAMP,
    ADD COLUMN resolution_note  VARCHAR(500);

-- Phân loại lại dữ liệu cũ: IGNORED có order_id chỉ xảy ra ở nhánh chuyển trùng.
UPDATE payment_transactions SET status = 'DUPLICATE'
WHERE status = 'IGNORED' AND order_id IS NOT NULL;

UPDATE payment_transactions t SET status = 'OVERPAID'
FROM payment_orders o
WHERE t.order_id = o.id AND t.status = 'MATCHED' AND t.amount > o.amount;

-- Badge "cần xử lý": lọc nhanh giao dịch chưa resolve theo status.
CREATE INDEX idx_payment_transactions_unresolved ON payment_transactions (status, created_at DESC)
    WHERE resolution IS NULL;
-- Thống kê theo ngày tiền về.
CREATE INDEX idx_payment_transactions_txdate ON payment_transactions (transaction_date);
-- Doanh thu theo ngày thanh toán.
CREATE INDEX idx_payment_orders_paid_at ON payment_orders (paid_at) WHERE status = 'PAID';
