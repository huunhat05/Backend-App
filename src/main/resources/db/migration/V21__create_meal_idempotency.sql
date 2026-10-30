-- Additive: existing app versions and clients do not use this table.
-- Keep records while an operation may be retried; deleting a record permits its key to write again.
CREATE TABLE meal_idempotency (
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    idempotency_key VARCHAR(128) COLLATE "C" NOT NULL,
    request_payload TEXT NOT NULL,
    response_payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (account_id, idempotency_key),
    CONSTRAINT ck_meal_idempotency_key CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{1,128}$')
);