CREATE TABLE portfolio_holdings (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT NOT NULL REFERENCES users (id),
    symbol        VARCHAR(20) NOT NULL,
    name          VARCHAR(200),
    currency      VARCHAR(3),
    shares        NUMERIC(24, 8) NOT NULL,
    average_price NUMERIC(24, 8) NOT NULL,
    purchase_date DATE,
    created_at    TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMP,
    CONSTRAINT uq_portfolio_holdings_user_symbol UNIQUE (user_id, symbol),
    CONSTRAINT ck_portfolio_holdings_shares_positive CHECK (shares > 0),
    CONSTRAINT ck_portfolio_holdings_average_price_positive CHECK (average_price > 0)
);

CREATE INDEX idx_portfolio_holdings_user_id ON portfolio_holdings (user_id);
