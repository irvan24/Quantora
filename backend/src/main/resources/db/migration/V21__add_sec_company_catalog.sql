CREATE TABLE sec_catalog_snapshot (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    refreshed_at timestamptz NOT NULL,
    listing_count integer NOT NULL CHECK (listing_count > 0)
);

CREATE TABLE sec_catalog_issuer (
    cik bigint PRIMARY KEY CHECK (cik BETWEEN 1 AND 9999999999),
    name text NOT NULL CHECK (name <> '')
);

CREATE TABLE sec_catalog_listing (
    cik bigint NOT NULL REFERENCES sec_catalog_issuer(cik),
    ticker text NOT NULL CHECK (ticker <> ''),
    exchange text NOT NULL,
    PRIMARY KEY (ticker, exchange, cik)
);

CREATE INDEX sec_catalog_listing_exchange ON sec_catalog_listing (exchange);
CREATE INDEX sec_catalog_listing_issuer ON sec_catalog_listing (cik);

CREATE TABLE sec_catalog_refresh_control (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    attempted_at timestamptz
);

INSERT INTO sec_catalog_refresh_control (singleton) VALUES (true);
