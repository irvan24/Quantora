-- Persistent Free/Pro usage quotas and one generation slot per account.

ALTER TABLE users
    ADD COLUMN plan VARCHAR(8) NOT NULL DEFAULT 'FREE';

ALTER TABLE users
    ADD CONSTRAINT users_plan_check CHECK (plan IN ('FREE', 'PRO'));

CREATE TABLE usage_counters (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    operation VARCHAR(32) NOT NULL,
    period_start DATE NOT NULL,
    used INTEGER NOT NULL CHECK (used >= 0),
    PRIMARY KEY (user_id, operation, period_start)
);

CREATE TABLE usage_ledger (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    operation VARCHAR(32) NOT NULL,
    idempotency_key VARCHAR(80) NOT NULL,
    period_start DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, operation, idempotency_key)
);

CREATE INDEX idx_usage_ledger_period ON usage_ledger (user_id, operation, period_start);

CREATE TABLE generation_slots (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    holder VARCHAR(80) NOT NULL,
    lease_until TIMESTAMPTZ NOT NULL
);
