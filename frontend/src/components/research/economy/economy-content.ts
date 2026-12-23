import type { EconomyIndicator } from "@/lib/economy";

// Geographic labels and learning copy are presentation. Availability and definitions come from the API.
export const countryGeography: Partial<Record<string, { flag: string; region: string }>> = {
  USA: { flag: "🇺🇸", region: "North America" },
};

export const indicatorCopy: Partial<Record<string, { label: string; convention: string; meaning: string; interpretation: string }>> = {
  real_gdp_growth: {
    label: "GDP growth",
    convention: "QoQ · non-annualized",
    meaning: "Real GDP measures the value of goods and services produced, adjusted for price changes.",
    interpretation: "This is the change from the previous quarter. An annualized rate projects that quarterly pace over a year. GDP measures output and leaves out how its gains are distributed.",
  },
  headline_inflation: {
    label: "Inflation",
    convention: "YoY · all-items CPI",
    meaning: "Headline inflation tracks how the price of a basket of consumer goods and services changes.",
    interpretation: "Compare the index with the same month a year earlier. A lower positive rate means prices are rising more slowly. The price level can still be higher than last year, and individual households face different price changes.",
  },
  unemployment_rate: {
    label: "Unemployment",
    convention: "% of the labor force · seasonally adjusted",
    meaning: "The unemployment rate measures the share of the civilian labor force that is unemployed.",
    interpretation: "It uses the labor force as its denominator. People outside the labor force are excluded, so changes in participation can affect how the rate moves.",
  },
  government_bond_yield_10y: {
    label: "10-year Treasury yield",
    convention: "Monthly average",
    meaning: "The 10-year Treasury yield is a market benchmark for longer-term US borrowing costs.",
    interpretation: "It can influence financing costs and discount rates. Its level reflects expected future rates, inflation and the compensation investors demand for holding longer-term debt. The Federal Reserve sets its policy target separately.",
  },
  industrial_production_growth: {
    label: "Industrial production growth",
    convention: "YoY · production volume",
    meaning: "Industrial production tracks output volumes in manufacturing, mining and utilities.",
    interpretation: "Volume growth can show changing demand for industrial goods and energy. Services are outside this measure.",
  },
  manufacturing_hourly_earnings_growth: {
    label: "Manufacturing hourly earnings",
    convention: "YoY · nominal",
    meaning: "This measures nominal hourly payroll earnings growth for production and nonsupervisory workers in manufacturing.",
    interpretation: "Changes can reflect both pay and the composition of jobs. The series covers manufacturing only and does not adjust for inflation.",
  },
  government_gross_debt_gdp: {
    label: "Gross government debt",
    convention: "General government",
    meaning: "Gross debt measures covered government liabilities relative to annual economic output.",
    interpretation: "The ratio can move with either debt or nominal GDP. OECD general government includes federal, state and local government. The US series includes covered employment-related pension liabilities and does not subtract financial assets.",
  },
  government_fiscal_balance_gdp: {
    label: "Government fiscal balance",
    convention: "General government",
    meaning: "The fiscal balance compares annual general government revenue and expenditure with GDP.",
    interpretation: "A positive value means net lending, and a negative value means net borrowing. Budget decisions and the economic cycle can both move the balance.",
  },
  government_net_interest_gdp: {
    label: "Net government interest spending",
    convention: "General government",
    meaning: "Net interest spending measures interest paid minus interest received by general government, relative to GDP.",
    interpretation: "Debt maturities, refinancing rates and interest income affect the ratio. It measures the net financing cost across government levels.",
  },
};

export const economyLabel = (indicator: EconomyIndicator) => indicatorCopy[indicator.id]?.label ?? indicator.name;
export const economyConvention = (indicator: EconomyIndicator) => indicatorCopy[indicator.id]?.convention ?? indicator.unit;

export const economyGroups = [
  { title: "Monetary Policy & Interest Rates", categories: ["MONETARY_POLICY"] },
  { title: "Growth & Economic Activity", categories: ["ACTIVITY"] },
  { title: "Prices & Labour Market", categories: ["PRICES", "LABOR"] },
  { title: "Public Finances", categories: ["PUBLIC_FINANCES"] },
];

export const overviewIndicators = ["real_gdp_growth", "headline_inflation", "unemployment_rate", "government_bond_yield_10y"];

export const usEconomyProfile = {
  currency: "US dollar (USD)",
  currencySource: "https://www.uscurrency.gov/",
  centralBank: "Federal Reserve",
  centralBankSource: "https://www.federalreserve.gov/aboutthefed/fedexplained/who-we-are.htm",
  structure: "Services account for most US output. Manufacturing and other goods-producing industries also contribute to GDP.",
  structureSource: "https://www.bea.gov/data/gdp/gdp-industry",
};

export const economicSensitivities = [
  { name: "Real estate", explanation: "Higher financing costs can make refinancing more expensive, especially when debt matures soon. The effect depends on leverage, lease terms and local demand." },
  { name: "Financials", explanation: "Changes in rates can affect both lending margins and funding costs. Credit quality, deposit costs and how quickly loans reprice also matter." },
  { name: "Industrials", explanation: "Stronger activity can support orders and production. Backlogs, end markets and input costs influence how much individual businesses benefit." },
];
