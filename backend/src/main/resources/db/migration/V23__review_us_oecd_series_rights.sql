-- US numeric observations only. See backend/ECONOMY.md for the source review.
UPDATE economic_series
SET registry_version = 2,
    approved_feed_evidence =
        '2026-12-18: OECD Data Explorer publishes KEI 4.0 and the official latest structure and pinned series respond. ' ||
        'NonProductionDataflow=true remains an operational caveat. ' ||
        'https://sdmx.oecd.org/public/rest/v1/dataflow/OECD.SDD.STES/DSD_KEI@DF_KEI/latest',
    producer_verified = true,
    original_producer = CASE indicator_id
        WHEN 'real_gdp_growth' THEN 'U.S. Bureau of Economic Analysis'
        ELSE 'U.S. Bureau of Labor Statistics'
    END,
    attribution = 'OECD, Key short-term economic indicators, OECD Data Explorer (series URL and access date in provenance). ' ||
        CASE indicator_id
            WHEN 'real_gdp_growth' THEN 'Underlying U.S. national accounts: U.S. Bureau of Economic Analysis. OECD quarterly growth is non-annualized.'
            WHEN 'headline_inflation' THEN 'Underlying CPI-U: U.S. Bureau of Labor Statistics. Year-over-year change calculated by OECD.'
            ELSE 'Underlying Current Population Survey: U.S. Bureau of Labor Statistics.'
        END
WHERE id IN ('usa:real_gdp_growth', 'usa:headline_inflation', 'usa:unemployment_rate')
  AND provider = 'OECD' AND dataset = 'OECD.SDD.STES,DSD_KEI@DF_KEI' AND dataset_version = '4.0'
  AND provider_key IN ('USA.Q.B1GQ_Q.GR._T.Y.G1', 'USA.M.CP.GR._Z._Z.GY', 'USA.M.UNEMP.PT_LF._T.Y._Z');

UPDATE economic_series_right r
SET decision = 'ALLOWED_WITH_CONDITIONS',
    verified_on = DATE '2026-12-18',
    conditions_confirmed = true,
    evidence = 'OECD Terms section 3: https://www.oecd.org/en/about/terms-conditions.html ; ' ||
        CASE s.indicator_id
            WHEN 'real_gdp_growth' THEN
                'BEA data reuse: https://www.bea.gov/help/faq/147 ; ' ||
                'OECD quarterly GDP methodology: https://www.oecd.org/content/dam/oecd/en/data/methods/OECD-Quarterly-GDP-Growth-Methodology.pdf ; ' ||
                '20 matching OECD QNA periods, all marked free for publication.'
            ELSE 'BLS public-domain data and credit policy: https://www.bls.gov/opub/copyright-information.htm ; ' ||
                'OECD exact reference metadata: https://sdmx.oecd.org/public/rest/v2/data/dataflow/OECD.SDD.STES/DSD_KEI@DF_KEI/4.0/' ||
                s.provider_key || '?attributes=msd&measures=none&lastNObservations=1'
        END,
    conditions = 'Numeric data only. Credit OECD and the US producer and supply the series URL and access date. ' ||
        'Carry attribution forward on redistribution and sublicensing. Disclose transformations. ' ||
        'Respect OECD API limits, source-specific notices and logo rights. Avoid implied endorsement.'
FROM economic_series s
WHERE r.series_id = s.id AND s.registry_version = 2
  AND s.id IN ('usa:real_gdp_growth', 'usa:headline_inflation', 'usa:unemployment_rate')
  AND r.decision = 'UNVERIFIED'
  AND r.usage IN ('DEVELOPMENT_RETRIEVAL', 'STORAGE', 'PUBLIC_DISPLAY', 'COMMERCIAL_USE', 'DERIVED_CALCULATIONS');
