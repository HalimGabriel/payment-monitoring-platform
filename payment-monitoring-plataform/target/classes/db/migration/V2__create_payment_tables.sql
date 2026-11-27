CREATE TABLE payment_transaction (
    id                  UUID           PRIMARY KEY,
    amount              NUMERIC(19, 4) NOT NULL,
    currency            VARCHAR(3)     NOT NULL,
    payment_method      VARCHAR(30)    NOT NULL,
    provider            VARCHAR(50)    NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    idempotency_key     VARCHAR(100)   NOT NULL,
    error_code          VARCHAR(50),
    error_message       VARCHAR(500),
    created_at          TIMESTAMPTZ    NOT NULL,
    updated_at          TIMESTAMPTZ    NOT NULL,
    completed_at        TIMESTAMPTZ,
    processing_time_ms  INTEGER,
    version             BIGINT         NOT NULL DEFAULT 0,

    CONSTRAINT uk_payment_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT ck_payment_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_payment_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_payment_status CHECK (
        status IN ('PENDING', 'PROCESSING', 'APPROVED', 'FAILED', 'TIMEOUT', 'CANCELLED')
    )
);

CREATE INDEX idx_payment_status_created   ON payment_transaction (status, created_at);
CREATE INDEX idx_payment_provider_created ON payment_transaction (provider, created_at);
CREATE INDEX idx_payment_created          ON payment_transaction (created_at);

CREATE TABLE transaction_status_history (
    id              BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id  UUID        NOT NULL REFERENCES payment_transaction (id),
    from_status     VARCHAR(20),
    to_status       VARCHAR(20) NOT NULL,
    changed_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_status_history_transaction ON transaction_status_history (transaction_id, changed_at);