CREATE TABLE economic_entity (
    id text PRIMARY KEY, code text UNIQUE NOT NULL, name text NOT NULL,
    kind text NOT NULL CHECK (kind IN ('COUNTRY', 'REGION', 'AGGREGATE'))
);

CREATE TABLE economic_indicator (
    id text PRIMARY KEY, name text NOT NULL, description text NOT NULL, category text NOT NULL,
    frequency text NOT NULL CHECK (frequency IN ('MONTHLY', 'QUARTERLY')),
    unit text NOT NULL, methodology text NOT NULL, adjustment text NOT NULL
);

CREATE TABLE economic_series (
    id text PRIMARY KEY,
    entity_id text NOT NULL REFERENCES economic_entity(id),
    indicator_id text NOT NULL REFERENCES economic_indicator(id),
    registry_version integer NOT NULL CHECK (registry_version > 0),
    provider text NOT NULL, dataset text NOT NULL, dataset_version text NOT NULL,
    provider_key text NOT NULL, original_producer text NOT NULL, producer_verified boolean NOT NULL,
    source_url text NOT NULL, attribution text NOT NULL, approved_feed_evidence text,
    UNIQUE (entity_id, indicator_id),
    UNIQUE (provider, dataset, dataset_version, provider_key)
);

CREATE TABLE economic_series_right (
    series_id text NOT NULL REFERENCES economic_series(id),
    usage text NOT NULL CHECK (usage IN ('DEVELOPMENT_RETRIEVAL', 'STORAGE', 'PUBLIC_DISPLAY',
        'COMMERCIAL_USE', 'DERIVED_CALCULATIONS', 'AI_INFERENCE', 'AI_ANSWER_RETENTION')),
    decision text NOT NULL CHECK (decision IN ('ALLOWED', 'ALLOWED_WITH_CONDITIONS', 'UNVERIFIED', 'PROHIBITED')),
    evidence text, verified_on date, conditions text, conditions_confirmed boolean NOT NULL DEFAULT false,
    PRIMARY KEY (series_id, usage),
    CHECK (decision NOT IN ('ALLOWED', 'ALLOWED_WITH_CONDITIONS')
        OR (NULLIF(btrim(evidence), '') IS NOT NULL AND verified_on IS NOT NULL)),
    CHECK (decision <> 'ALLOWED_WITH_CONDITIONS' OR NULLIF(btrim(conditions), '') IS NOT NULL)
);

CREATE TABLE economic_sync_run (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    series_id text NOT NULL REFERENCES economic_series(id),
    attempted_at timestamptz NOT NULL DEFAULT now(), completed_at timestamptz,
    requested_from date NOT NULL, requested_to date NOT NULL,
    outcome text NOT NULL CHECK (outcome IN ('RUNNING', 'SUCCESS', 'FAILED')),
    request_url text, failure_kind text, retry_not_before timestamptz
);
CREATE INDEX economic_sync_series_latest ON economic_sync_run(series_id, attempted_at DESC, id DESC);

CREATE TABLE economic_observation (
    series_id text NOT NULL REFERENCES economic_series(id),
    period_start date NOT NULL,
    value numeric(30, 15),
    status text,
    retrieved_at timestamptz NOT NULL,
    published_on date,
    run_id bigint NOT NULL REFERENCES economic_sync_run(id),
    PRIMARY KEY (series_id, period_start),
    CHECK (period_start = date_trunc('month', period_start)::date)
);

CREATE TABLE economic_observation_revision (
    series_id text NOT NULL, period_start date NOT NULL,
    superseded_by_run_id bigint NOT NULL REFERENCES economic_sync_run(id),
    previous_value numeric(30, 15), previous_status text,
    previous_retrieved_at timestamptz NOT NULL, previous_published_on date,
    previous_run_id bigint NOT NULL REFERENCES economic_sync_run(id),
    PRIMARY KEY (series_id, period_start, superseded_by_run_id),
    FOREIGN KEY (series_id, period_start) REFERENCES economic_observation(series_id, period_start)
);

INSERT INTO economic_entity VALUES ('united-states', 'USA', 'United States', 'COUNTRY');

INSERT INTO economic_indicator VALUES
('real_gdp_growth', 'Real GDP growth', 'Change in inflation-adjusted economic output.', 'ACTIVITY',
 'QUARTERLY', 'PERCENT_CHANGE', 'Real GDP volume, quarter over quarter, non-annualized.', 'CALENDAR_AND_SEASONALLY_ADJUSTED'),
('headline_inflation', 'Headline inflation', 'Annual change in consumer prices.', 'PRICES',
 'MONTHLY', 'PERCENT_CHANGE', 'All-items CPI-U for the U.S. city average. OECD calculates the same-month year-over-year change.', 'NOT_SEASONALLY_ADJUSTED'),
('unemployment_rate', 'Unemployment rate', 'Total unemployment as a share of the labor force.', 'LABOR',
 'MONTHLY', 'PERCENT_OF_LABOR_FORCE', 'BLS Current Population Survey. Civilian noninstitutional population age 16 and older. Denominator is the civilian labor force.', 'CALENDAR_AND_SEASONALLY_ADJUSTED');

INSERT INTO economic_series
    (id, entity_id, indicator_id, registry_version, provider, dataset, dataset_version,
     provider_key, original_producer, producer_verified, source_url, attribution)
SELECT 'usa:' || indicator, 'united-states', indicator, 1, 'OECD', 'OECD.SDD.STES,DSD_KEI@DF_KEI', '4.0',
    key, producer, verified,
    'https://sdmx.oecd.org/public/rest/v1/data/OECD.SDD.STES,DSD_KEI@DF_KEI,4.0/' || key,
    'OECD, Key short-term economic indicators, OECD Data Explorer. Credit the original producer and include the source URL and retrieval date.'
FROM (VALUES
 ('real_gdp_growth', 'USA.Q.B1GQ_Q.GR._T.Y.G1', 'U.S. Bureau of Economic Analysis (candidate)', false),
 ('headline_inflation', 'USA.M.CP.GR._Z._Z.GY', 'U.S. Bureau of Labor Statistics', true),
 ('unemployment_rate', 'USA.M.UNEMP.PT_LF._T.Y._Z', 'U.S. Bureau of Labor Statistics', true)
) AS registry(indicator, key, producer, verified);

INSERT INTO economic_series_right (series_id, usage, decision, evidence)
SELECT id, usage, 'UNVERIFIED', 'https://www.oecd.org/en/about/terms-conditions.html#data'
FROM economic_series CROSS JOIN unnest(ARRAY['DEVELOPMENT_RETRIEVAL', 'STORAGE',
    'PUBLIC_DISPLAY', 'COMMERCIAL_USE', 'DERIVED_CALCULATIONS', 'AI_INFERENCE', 'AI_ANSWER_RETENTION']) AS rights(usage);
