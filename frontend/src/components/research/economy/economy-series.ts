import { canShowEconomyValue, type EconomyFrequency, type EconomyHistory, type EconomyObservation, type EconomyRange } from "@/lib/economy";

const monthFormat = new Intl.DateTimeFormat("en-US", { month: "short", year: "numeric", timeZone: "UTC" });
const dateFormat = new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", year: "numeric", timeZone: "UTC" });
const valueFormat = new Intl.NumberFormat("en-US", { minimumFractionDigits: 1, maximumFractionDigits: 2 });
const tooltipFormat = new Intl.NumberFormat("en-US", { maximumFractionDigits: 15 });

export function formatEconomyValue(value: number, unit: EconomyObservation["unit"], precise = false) {
  const suffix = unit === "PERCENT_OF_GDP" ? "% of GDP" : unit === "PERCENT_PER_ANNUM" ? "% p.a." : "%";
  return `${(precise ? tooltipFormat : valueFormat).format(value)}${suffix}`;
}
export const formatEconomyDate = (date: string) => dateFormat.format(new Date(date));

export function formatEconomyPeriod(date: string, frequency: EconomyFrequency) {
  if (frequency === "ANNUAL") return date.slice(0, 4);
  if (frequency === "QUARTERLY") return `Q${Math.ceil(Number(date.slice(5, 7)) / 3)} ${date.slice(0, 4)}`;
  return monthFormat.format(new Date(date));
}

function monthIndex(date: string) {
  return Number(date.slice(0, 4)) * 12 + Number(date.slice(5, 7)) - 1;
}

function monthStart(index: number) {
  return `${Math.floor(index / 12)}-${String(index % 12 + 1).padStart(2, "0")}-01`;
}

const frequencyMonths: Record<EconomyFrequency, number> = { MONTHLY: 1, QUARTERLY: 3, ANNUAL: 12 };

export function economyWindow(years: EconomyRange, frequency: EconomyFrequency, today: string) {
  const months = frequencyMonths[frequency];
  const annualEnd = Number(today.slice(0, 4)) - 1;
  const to = frequency === "ANNUAL" ? `${annualEnd}-12-31` : today;
  const current = monthIndex(to);
  const end = current - current % months;
  return { from: monthStart(end - years * 12 + months), to };
}

export function showObservation(point: EconomyObservation | null): point is EconomyObservation & { value: number } {
  return point !== null && canShowEconomyValue(point.availability) && point.value !== null && Number.isFinite(point.value);
}

export const observationStatus: Partial<Record<string, string>> = {
  B: "Break in series", D: "Definition differs", E: "Estimated", P: "Provisional",
};

export function chartPeriods(history: EconomyHistory, frequency: EconomyFrequency) {
  const observations = new Map(
    (canShowEconomyValue(history.availability) ? history.observations : []).map((point) => [point.periodStart, point]),
  );
  const months = frequencyMonths[frequency];
  const start = monthIndex(history.from);
  const periods = [];
  for (let month = start - start % months; month <= monthIndex(history.to); month += months) {
    const period = monthStart(month);
    const point = observations.get(period) ?? null;
    periods.push({ period, value: showObservation(point) ? point.value : null, status: point?.status ?? null, locallyRevised: point?.locallyRevised ?? false });
  }
  return periods;
}
