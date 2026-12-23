import { api } from "@/lib/auth";
import type { PricePoint } from "@/lib/instruments";

export type ThesisStatus = "DRAFT" | "ACTIVE" | "NEEDS_REVIEW";

export type Holding = {
  id: number;
  symbol: string;
  name: string | null;
  currency: string | null;
  shares: number;
  averagePrice: number;
  purchaseDate: string | null;
  costBasis: number;
  price: number | null;
  priceAsOf: string | null;
  marketValue: number | null;
  totalReturn: number | null;
  totalReturnPercent: number | null;
  dayChange: number | null;
  weight: number | null;
  thesis: { id: number; status: ThesisStatus } | null;
};

export type PortfolioSummary = {
  currency: string | null;
  mixedCurrencies: boolean;
  holdingsCount: number;
  pricedCount: number;
  marketValue: number | null;
  costBasis: number | null;
  totalReturn: number | null;
  totalReturnPercent: number | null;
  dayChange: number | null;
  dayChangePercent: number | null;
  asOf: string | null;
};

export type Portfolio = {
  summary: PortfolioSummary;
  holdings: Holding[];
};

export type PerformanceUnavailableReason = "NO_HOLDINGS" | "MIXED_CURRENCIES" | "NO_PRICE_HISTORY";

export type Performance = {
  currency: string | null;
  points: { date: string; value: number }[];
  excludedSymbols: string[];
  benchmark: { symbol: string; label: string; points: PricePoint[] } | null;
  unavailableReason: PerformanceUnavailableReason | null;
};

export type HoldingInput = {
  shares: string;
  averagePrice: string;
  purchaseDate: string | null;
};

export const GAIN_COLOR = "var(--sapio-gain)";
export const LOSS_COLOR = "var(--sapio-loss)";

export function formatMoney(value: number | null | undefined, currency: string | null, digits = 2) {
  if (value == null || Number.isNaN(value)) {
    return null;
  }
  const options: Intl.NumberFormatOptions = { minimumFractionDigits: digits, maximumFractionDigits: digits };
  if (currency) {
    try {
      return new Intl.NumberFormat("en-US", { ...options, style: "currency", currency }).format(value);
    } catch {
      // Unknown currency code: fall through to a plain number with the code appended.
    }
  }
  const plain = new Intl.NumberFormat("en-US", options).format(value);
  return currency ? `${plain} ${currency}` : plain;
}

export function formatSignedMoney(value: number | null | undefined, currency: string | null, digits = 2) {
  if (value == null || Number.isNaN(value)) {
    return null;
  }
  return `${value >= 0 ? "+" : "−"}${formatMoney(Math.abs(value), currency, digits)}`;
}

export function formatSignedRatio(value: number | null | undefined, digits = 1) {
  if (value == null || Number.isNaN(value)) {
    return null;
  }
  return `${value >= 0 ? "+" : "−"}${Math.abs(value * 100).toFixed(digits)}%`;
}

export function formatWeight(value: number | null | undefined, digits = 1) {
  if (value == null || Number.isNaN(value)) {
    return null;
  }
  return `${(value * 100).toFixed(digits)}%`;
}

export function formatShares(value: number) {
  return new Intl.NumberFormat("en-US", { maximumFractionDigits: 8 }).format(value);
}

export function signColor(value: number | null | undefined) {
  if (value == null) {
    return "var(--sapio-dim)";
  }
  return value >= 0 ? GAIN_COLOR : LOSS_COLOR;
}

export function holdingName(holding: Pick<Holding, "name" | "symbol">) {
  return holding.name?.trim() || holding.symbol;
}

export async function getPortfolio(signal?: AbortSignal) {
  return api<Portfolio>("/api/portfolio", { signal });
}

export async function getPortfolioPerformance(signal?: AbortSignal) {
  return api<Performance>("/api/portfolio/performance", { signal });
}

export async function addHolding(symbol: string, input: HoldingInput) {
  return api<Holding>("/api/portfolio/holdings", {
    method: "POST",
    body: JSON.stringify({ symbol, ...input }),
  });
}

export async function updateHolding(id: number, input: HoldingInput) {
  return api<Holding>(`/api/portfolio/holdings/${id}`, {
    method: "PUT",
    body: JSON.stringify(input),
  });
}

export async function removeHolding(id: number) {
  return api<void>(`/api/portfolio/holdings/${id}`, { method: "DELETE" });
}
