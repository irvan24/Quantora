-- Guest activity, creating IP, and cumulative demo quotas that survive a new session.

ALTER TABLE users
    ADD COLUMN last_seen_at TIMESTAMP;

ALTER TABLE users
    ADD COLUMN demo_ip VARCHAR(64);

UPDATE users
SET last_seen_at = COALESCE(updated_at, created_at)
WHERE anonymous = TRUE;

CREATE INDEX idx_users_anonymous_last_seen
    ON users (anonymous, last_seen_at);

CREATE TABLE demo_quota_counters (
    scope VARCHAR(16) NOT NULL,
    scope_key VARCHAR(64) NOT NULL,
    operation VARCHAR(32) NOT NULL,
    period_start DATE NOT NULL,
    used INTEGER NOT NULL CHECK (used >= 0),
    PRIMARY KEY (scope, scope_key, operation, period_start)
);

CREATE TABLE demo_quota_ledger (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    operation VARCHAR(32) NOT NULL,
    idempotency_key VARCHAR(80) NOT NULL,
    period_start DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, operation, idempotency_key)
);
