-- SEC issuer cache is independent of the catalog snapshot's replaceable issuer rows.
CREATE TABLE sec_business_filing (
    cik bigint PRIMARY KEY CHECK (cik > 0),
    payload jsonb NOT NULL,
    next_check_at timestamptz NOT NULL,
    last_check_failed boolean NOT NULL DEFAULT false
);
