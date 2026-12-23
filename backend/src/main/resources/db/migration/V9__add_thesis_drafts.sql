-- Autosaved working copy of a thesis that has not been saved yet, one per user and company.
CREATE TABLE thesis_drafts (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES users (id),
    symbol     VARCHAR(20) NOT NULL,
    content    VARCHAR(20000) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_thesis_drafts_user_symbol UNIQUE (user_id, symbol)
);
