import { api } from "@/lib/auth";

export type EconomyAvailability = "AVAILABLE" | "STALE" | "MISSING" | "UNSUPPORTED" | "PROVIDER_UNAVAILABLE" | "NOT_LICENSED";
export type EconomyFrequency = "MONTHLY" | "QUARTERLY" | "ANNUAL";
export type EconomyRange = 1 | 3 | 5;

export type EconomyCountry = { code: string; name: string; availability: EconomyAvailability };
export type EconomySource = {
  provider: string;
  dataset: string;
  datasetVersion: string;
  seriesKey: string;
  producer: string;
  producerVerified: boolean;
  url: string;
  attribution: string;
};
export type EconomyIndicator = {
  id: string;
  name: string;
  description: string;
  category: string;
  frequency: EconomyFrequency;
  unit: "PERCENT_CHANGE" | "PERCENT_OF_LABOR_FORCE" | "PERCENT_PER_ANNUM" | "PERCENT_OF_GDP";
  methodology: string;
  adjustment: string;
  registryVersion: number;
  source: EconomySource;
  availability: EconomyAvailability;
  lastSuccessfulSync: string | null;
};
export type EconomyObservation = {
  indicatorId: string;
  periodStart: string;
  periodEnd: string;
  value: number | null;
  frequency: EconomyFrequency;
  unit: EconomyIndicator["unit"];
  status: string | null;
  retrievedAt: string;
  publishedOn: string | null;
  locallyRevised: boolean;
  source: EconomySource;
  availability: EconomyAvailability;
};
export type EconomyItem = { indicator: EconomyIndicator; latest: EconomyObservation | null };
export type EconomyOverview = { countryCode: string; availability: EconomyAvailability; indicators: EconomyItem[] };
export type EconomyHistory = {
  countryCode: string;
  indicatorId: string;
  availability: EconomyAvailability;
  indicator: EconomyIndicator | null;
  from: string;
  to: string;
  observations: EconomyObservation[];
};

const countries = "/api/economy/countries";
const countryApi = (code: string) => `${countries}/${encodeURIComponent(code)}`;

export function listEconomyCountries(signal: AbortSignal) {
  return api<EconomyCountry[]>(countries, { signal });
}

export function getEconomyOverview(code: string, signal: AbortSignal) {
  return api<EconomyOverview>(`${countryApi(code)}/overview`, { signal });
}

export function getEconomyHistory(code: string, indicator: string, from: string, to: string, signal: AbortSignal) {
  const params = new URLSearchParams({ from, to });
  return api<EconomyHistory>(
    `${countryApi(code)}/indicators/${encodeURIComponent(indicator)}/observations?${params}`,
    { signal },
  );
}

export function countryPath(code: string, indicator?: string, years: EconomyRange = 1) {
  const base = `/research/economy/${encodeURIComponent(code.toLowerCase())}`;
  if (!indicator) return base;
  const query = new URLSearchParams({ indicator });
  if (years !== 1) query.set("range", String(years));
  return `${base}?${query}`;
}

export const economyAvailability: Record<EconomyAvailability, string> = {
  AVAILABLE: "Available",
  STALE: "Last recorded data",
  MISSING: "No observations available",
  UNSUPPORTED: "This data is not supported",
  PROVIDER_UNAVAILABLE: "The data provider is temporarily unavailable",
  NOT_LICENSED: "This data is not available for display",
};

export function canShowEconomyValue(state: EconomyAvailability) {
  return state === "AVAILABLE" || state === "STALE";
}
