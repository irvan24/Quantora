-- Email verification and session invalidation after a password change.
-- Existing accounts keep access: they were created before verification existed,
-- already used the product, and blocking them would lock them out of their data.
-- New registrations after this migration start unverified.

ALTER TABLE users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN email_verified_at TIMESTAMP,
    ADD COLUMN auth_version INTEGER NOT NULL DEFAULT 0;

UPDATE users
SET email_verified = TRUE,
    email_verified_at = COALESCE(created_at, NOW())
WHERE email_verified = FALSE;

CREATE TABLE email_verification_tokens (
    id          BIGSERIAL PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    user_id     BIGINT NOT NULL REFERENCES users (id),
    expires_at  TIMESTAMP NOT NULL,
    used        BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_email_verification_tokens_user_id ON email_verification_tokens (user_id);
