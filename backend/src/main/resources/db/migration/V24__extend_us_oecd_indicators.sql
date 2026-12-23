ALTER TABLE economic_indicator DROP CONSTRAINT economic_indicator_frequency_check;
ALTER TABLE economic_indicator ADD CONSTRAINT economic_indicator_frequency_check
    CHECK (frequency IN ('MONTHLY', 'QUARTERLY', 'ANNUAL'));

ALTER TABLE economic_series ADD COLUMN key_dimensions text[] NOT NULL
    DEFAULT ARRAY['REF_AREA','FREQ','MEASURE','UNIT_MEASURE','ACTIVITY','ADJUSTMENT','TRANSFORMATION'];
ALTER TABLE economic_series ADD CONSTRAINT economic_series_key_dimensions_check
    CHECK (cardinality(key_dimensions) = cardinality(string_to_array(provider_key, '.'))
           AND key_dimensions @> ARRAY['REF_AREA','FREQ','MEASURE','UNIT_MEASURE']);

INSERT INTO economic_indicator VALUES
('government_bond_yield_10y', '10-year Treasury yield', 'Monthly average yield on ten-year US Treasury securities.',
 'MONETARY_POLICY', 'MONTHLY', 'PERCENT_PER_ANNUM',
 'Constant-maturity yield from the US Treasury yield curve. Monthly arithmetic average of business-day yields, expressed in percent per annum.', 'NOT_APPLICABLE'),
('industrial_production_growth', 'Industrial production growth', 'Annual growth in real industrial output.',
 'ACTIVITY', 'MONTHLY', 'PERCENT_CHANGE',
 'Production volume across manufacturing, mining, and electric and gas utilities. OECD reports the year-over-year change for the adjusted aggregate.', 'CALENDAR_AND_SEASONALLY_ADJUSTED'),
('manufacturing_hourly_earnings_growth', 'Manufacturing hourly earnings growth', 'Annual growth in nominal hourly earnings in manufacturing.',
 'LABOR', 'MONTHLY', 'PERCENT_CHANGE',
 'Year-over-year change in adjusted nominal hourly earnings for US manufacturing production and nonsupervisory workers. Gross payroll earnings include eligible overtime and exclude irregular bonuses and benefits. Not deflated for inflation.', 'CALENDAR_AND_SEASONALLY_ADJUSTED'),
('government_gross_debt_gdp', 'General government gross debt', 'Gross general government debt as a share of GDP.',
 'PUBLIC_FINANCES', 'ANNUAL', 'PERCENT_OF_GDP',
 'OECD Government at a Glance annual SNA measure for general government. Gross covered debt liabilities include US employment-related pension liabilities and cover federal, state and local government. This is the OECD ratio as published.', 'NOT_APPLICABLE'),
('government_fiscal_balance_gdp', 'General government fiscal balance', 'Annual general government net lending or borrowing as a share of GDP.',
 'PUBLIC_FINANCES', 'ANNUAL', 'PERCENT_OF_GDP',
 'OECD SNA general government revenue less expenditure, divided by GDP. A negative balance indicates net borrowing (a deficit). Coverage includes federal, state and local government and social security funds.', 'NOT_APPLICABLE'),
('government_net_interest_gdp', 'General government net interest spending', 'Annual general government net interest spending as a share of GDP.',
 'PUBLIC_FINANCES', 'ANNUAL', 'PERCENT_OF_GDP',
 'OECD annual SNA ratio of interest paid less interest received by general government to GDP. This measures net interest costs across levels of government.', 'NOT_APPLICABLE');

WITH flows(code,dataset,version,dimensions,title) AS (VALUES
 ('FIN','OECD.SDD.STES,DSD_STES@DF_FINMARK','4.0',
  ARRAY['REF_AREA','FREQ','MEASURE','UNIT_MEASURE','ACTIVITY','ADJUSTMENT','TRANSFORMATION','TIME_HORIZ','METHODOLOGY'], 'Financial market'),
 ('KEI','OECD.SDD.STES,DSD_KEI@DF_KEI','4.0',
  ARRAY['REF_AREA','FREQ','MEASURE','UNIT_MEASURE','ACTIVITY','ADJUSTMENT','TRANSFORMATION'], 'Key short-term economic indicators'),
 ('GOV','OECD.GOV.GIP,DSD_GOV@DF_GOV_PF_YU','1.0',
  ARRAY['FREQ','REF_AREA','MEASURE','UNIT_MEASURE','SECTOR','EDITION','CATEGORY'], 'Public finance main indicators – Government at a Glance, yearly updates')
), definitions(indicator,flow,key,producer,credit) AS (VALUES
 ('government_bond_yield_10y','FIN','USA.M.IRLT.PA._Z._Z._Z._Z.N',
  'U.S. Treasury and Federal Reserve Board', 'U.S. Treasury constant-maturity yields, disseminated by the Federal Reserve Board (H.15), monthly average.'),
 ('industrial_production_growth','KEI','USA.M.PRVM.GR.BTE.Y.GY',
  'Federal Reserve Board', 'Federal Reserve Board G.17 published aggregate; year-over-year growth in OECD KEI.'),
 ('manufacturing_hourly_earnings_growth','KEI','USA.M.H_EARN.GR.C.Y.GY',
  'U.S. Bureau of Labor Statistics', 'BLS manufacturing production and nonsupervisory payroll earnings; year-over-year growth in OECD KEI.'),
 ('government_gross_debt_gdp','GOV','A.USA.GGD.PT_B1GQ.S13.YU.PF',
  'OECD National Accounts Statistics (U.S. general government financial accounts)', 'OECD SNA harmonization of consolidated U.S. financial accounts; ratio to GDP.'),
 ('government_fiscal_balance_gdp','GOV','A.USA.GNLB.PT_B1GQ.S13.YU.PF',
  'OECD National Accounts Statistics (U.S. general government accounts)', 'OECD SNA harmonization of U.S. general government accounts; ratio to GDP.'),
 ('government_net_interest_gdp','GOV','A.USA.GGINTN.PT_B1GQ.S13.YU.PF',
  'OECD National Accounts Statistics (U.S. general government accounts)', 'OECD SNA harmonization of U.S. general government accounts; net interest ratio to GDP.')
)
INSERT INTO economic_series
 (id,entity_id,indicator_id,registry_version,provider,dataset,dataset_version,provider_key,original_producer,
  producer_verified,source_url,attribution,approved_feed_evidence,key_dimensions)
SELECT 'usa:'||d.indicator,'united-states',d.indicator,3,'OECD',f.dataset,f.version,d.key,d.producer,
       true, 'https://sdmx.oecd.org/public/rest/v1/data/'||f.dataset||','||f.version||'/'||d.key,
       'OECD, '||f.title||', OECD Data Explorer (series URL and access date in provenance). '||d.credit,
       'Verified 2026-12-18 in the official OECD REST catalog and live exact US data. See backend/ECONOMY.md.',f.dimensions
FROM definitions d JOIN flows f ON f.code=d.flow;

INSERT INTO economic_series_right (series_id,usage,decision,evidence,verified_on,conditions,conditions_confirmed)
SELECT s.id, u.usage,
       CASE WHEN u.usage LIKE 'AI_%' THEN 'UNVERIFIED' ELSE 'ALLOWED_WITH_CONDITIONS' END,
       'OECD Data terms section 3: https://www.oecd.org/en/about/terms-conditions.html ; ' ||
       CASE s.indicator_id
           WHEN 'government_bond_yield_10y' THEN 'U.S. Treasury published curve: https://home.treasury.gov/resource-center/data-chart-center/interest-rates ; Federal Reserve H.15: https://www.federalreserve.gov/releases/h15/ ; Board published data policy: https://www.federalreserve.gov/disclaimer.htm'
           WHEN 'industrial_production_growth' THEN 'Published Federal Reserve G.17 aggregate: https://www.federalreserve.gov/releases/g17/about.htm ; Board published data policy: https://www.federalreserve.gov/disclaimer.htm'
           WHEN 'manufacturing_hourly_earnings_growth' THEN
               'BLS reuse: https://www.bls.gov/opub/copyright-information.htm ; OECD Hourly Earnings metadata and matching manufacturing index: https://sdmx.oecd.org/public/rest/v2/data/dataflow/OECD.SDD.TPS/DSD_EAR@DF_HOU_EAR/1.0/USA.EAR.IX.Y.C.S1.M?attributes=msd&measures=none&lastNObservations=1'
           ELSE 'OECD SNA sources annex: https://www.oecd.org/en/publications/government-at-a-glance-2025_0efd0bcd-en/full-report/reporting-systems-and-sources-of-countries-for-government-in-the-national-accounts-statistics_dfdc0d72.html ; BEA data terms: https://www.bea.gov/help/faq/147'
       END,
       CASE WHEN u.usage NOT LIKE 'AI_%' THEN DATE '2026-12-18' END,
       CASE WHEN u.usage NOT LIKE 'AI_%' THEN
           'Published aggregate numeric data only. Credit OECD and the producer with the exact series URL and access date. Carry attribution forward and disclose transformations. Respect API limits, source-specific notices and logo rights. Avoid implied endorsement.'
       END,
       u.usage NOT LIKE 'AI_%'
FROM economic_series s
CROSS JOIN unnest(ARRAY['DEVELOPMENT_RETRIEVAL','STORAGE','PUBLIC_DISPLAY','COMMERCIAL_USE',
      'DERIVED_CALCULATIONS','AI_INFERENCE','AI_ANSWER_RETENTION']) AS u(usage)
WHERE s.registry_version = 3 AND s.entity_id = 'united-states';
