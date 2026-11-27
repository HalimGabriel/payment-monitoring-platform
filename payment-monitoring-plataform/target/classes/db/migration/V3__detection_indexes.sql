-- Detection rules read payments by the moment they reached a final status.
-- Partial indexes: payments still in flight (completed_at IS NULL) are not indexed.
CREATE INDEX idx_payment_completed
    ON payment_transaction (completed_at)
    WHERE completed_at IS NOT NULL;

CREATE INDEX idx_payment_provider_completed
    ON payment_transaction (provider, completed_at)
    WHERE completed_at IS NOT NULL;