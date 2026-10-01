-- ============================================================
-- V12: Thanh toán chuyển khoản qua SePay (payment_orders, payment_transactions)
-- ============================================================

-- 1 dòng = 1 phiên checkout (QR chuyển khoản). Số tiền/số ngày do server tính theo cycle,
-- client không bao giờ gửi amount. order_code nằm trong nội dung CK ("SEVQR SNAFxxxxxxxx")
-- để webhook SePay khớp về đơn. id/created_at/updated_at do app gán (BaseEntity).
CREATE TABLE payment_orders (
    id                    UUID            PRIMARY KEY,
    account_id            UUID            NOT NULL,
    order_code            VARCHAR(20)     NOT NULL,
    cycle                 VARCHAR(20)     NOT NULL
                              CONSTRAINT chk_payment_orders_cycle CHECK (cycle IN ('MONTHLY', 'YEARLY')),
    method                VARCHAR(20)     NOT NULL
                              CONSTRAINT chk_payment_orders_method CHECK (method IN ('BANK_QR')),
    amount                BIGINT          NOT NULL
                              CONSTRAINT chk_payment_orders_amount CHECK (amount > 0),
    days                  INT             NOT NULL
                              CONSTRAINT chk_payment_orders_days CHECK (days > 0),
    status                VARCHAR(20)     NOT NULL
                              CONSTRAINT chk_payment_orders_status
                              CHECK (status IN ('PENDING', 'PAID', 'EXPIRED', 'CANCELED')),
    expires_at            TIMESTAMP       NOT NULL,
    paid_at               TIMESTAMP,
    canceled_at           TIMESTAMP,
    sepay_transaction_id  BIGINT,
    created_at            TIMESTAMP       NOT NULL,
    updated_at            TIMESTAMP,
    CONSTRAINT uq_payment_orders_order_code UNIQUE (order_code),
    CONSTRAINT fk_payment_orders_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
);

-- Tìm đơn PENDING gần nhất của user / đếm đơn tạo gần đây.
CREATE INDEX idx_payment_orders_account_created ON payment_orders (account_id, created_at DESC);
-- Dọn/thống kê đơn quá hạn.
CREATE INDEX idx_payment_orders_status_expires ON payment_orders (status, expires_at);

-- 1 dòng = 1 webhook giao dịch SePay đã nhận (kể cả giao dịch không khớp đơn nào).
-- sepay_id UNIQUE là chốt idempotency: SePay retry/gửi trùng → insert lỗi unique → bỏ qua.
-- order_id nullable: giao dịch không khớp mã đơn vẫn được lưu để đối soát tay.
CREATE TABLE payment_transactions (
    id                UUID            PRIMARY KEY,
    sepay_id          BIGINT          NOT NULL,
    order_id          UUID,
    gateway           VARCHAR(100),
    transfer_type     VARCHAR(10),
    amount            BIGINT          NOT NULL,
    content           TEXT,
    account_number    VARCHAR(50),
    reference_code    VARCHAR(100),
    transaction_date  TIMESTAMP,
    raw_payload       TEXT            NOT NULL,
    status            VARCHAR(20)     NOT NULL
                          CONSTRAINT chk_payment_transactions_status
                          CHECK (status IN ('MATCHED', 'UNMATCHED', 'UNDERPAID', 'IGNORED')),
    created_at        TIMESTAMP       NOT NULL,
    updated_at        TIMESTAMP,
    CONSTRAINT uq_payment_transactions_sepay_id UNIQUE (sepay_id),
    CONSTRAINT fk_payment_transactions_order FOREIGN KEY (order_id)
        REFERENCES payment_orders (id) ON DELETE SET NULL
);

CREATE INDEX idx_payment_transactions_order ON payment_transactions (order_id);
CREATE INDEX idx_payment_transactions_status_created ON payment_transactions (status, created_at DESC);
