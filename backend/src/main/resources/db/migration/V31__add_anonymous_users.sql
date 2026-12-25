-- Public demo visitors receive an isolated anonymous account. Existing users stay signed-in accounts.

ALTER TABLE users
    ADD COLUMN anonymous BOOLEAN NOT NULL DEFAULT FALSE;
