import { formatShortDate } from "@/lib/format";
import { formatCompactMoney, formatPrice, type CompanyProfile, type StatementLine } from "@/lib/instruments";
import type { ReviewVerdict, Thesis, ThesisInput } from "@/lib/theses";

export type Point = { id: string; text: string; source?: string };
export type Insight = { id: string; text: string; area: string; target: "why" | "risks" };
export type ValuationSnapshot = { price: string | null; pe: string | null; forwardPe: string | null; priceToFcf: string | null; date: string };

/** The editable parts of a thesis. `conds` are the "what would change my mind" signals. */
export type ThesisFields = {
  view: string;
  why: Point[];
  drivers: Point[];
  risks: Point[];
  conds: Point[];
};

export type PointField = "why" | "drivers" | "risks" | "conds";

export const SECTION_LABELS = ["My view", "Why this company", "Growth drivers", "Risks", "What would change my mind"];

export function emptyPoint(): Point {
  return { id: uid(), text: "" };
}

export function emptyFields(): ThesisFields {
  return { view: "", why: [emptyPoint()], drivers: [], risks: [emptyPoint()], conds: [emptyPoint()] };
}

/** Lists that start with one empty row in the editor get it back when empty. */
export function withEditorRows(fields: ThesisFields): ThesisFields {
  return {
    view: fields.view,
    why: fields.why.length ? fields.why : [emptyPoint()],
    drivers: fields.drivers,
    risks: fields.risks.length ? fields.risks : [emptyPoint()],
    conds: fields.conds.length ? fields.conds : [emptyPoint()],
  };
}

/**
 * Structured content stored in the thesis `points` field. It holds no status: the status is
 * the thesis's own column. Older theses also carried a `status` key, which is ignored.
 */
type ThesisContent = { why: Point[]; drivers: Point[]; risks: Point[]; snapshot: ValuationSnapshot | null };

export function fieldsFromThesis(thesis: Thesis): { fields: ThesisFields; snapshot: ValuationSnapshot | null } {
  const content = parseContent(thesis.points);
  const conds = (thesis.invalidation ?? "")
    .split("\n")
    .map((text) => text.trim())
    .filter(Boolean)
    .map((text) => ({ id: uid(), text }));
  return {
    fields: withEditorRows({ view: thesis.thesisBody ?? "", why: content.why, drivers: content.drivers, risks: content.risks, conds }),
    snapshot: content.snapshot,
  };
}

export function toThesisInput(
  company: CompanyProfile,
  fields: ThesisFields,
  status: ThesisInput["status"],
  snapshot: ValuationSnapshot | null,
): ThesisInput {
  const content: ThesisContent = { why: kept(fields.why), drivers: kept(fields.drivers), risks: kept(fields.risks), snapshot };
  return {
    title: `${displayName(company)} thesis`.slice(0, 120),
    symbol: company.symbol,
    thesisBody: fields.view.trim(),
    invalidation: fields.conds.map((point) => point.text.trim()).filter(Boolean).join("\n") || undefined,
    points: JSON.stringify(content),
    status,
  };
}

function parseContent(raw: string | null): ThesisContent {
  const empty: ThesisContent = { why: [], drivers: [], risks: [], snapshot: null };
  if (!raw) {
    return empty;
  }
  try {
    const parsed = JSON.parse(raw) as Partial<ThesisContent>;
    return {
      why: Array.isArray(parsed.why) ? parsed.why.filter((point) => point?.text) : [],
      drivers: Array.isArray(parsed.drivers) ? parsed.drivers.filter((point) => point?.text) : [],
      risks: Array.isArray(parsed.risks) ? parsed.risks.filter((point) => point?.text) : [],
      snapshot: parsed.snapshot?.date ? parsed.snapshot : null,
    };
  } catch {
    return empty;
  }
}

/** Draft autosave content: the editor fields as typed. */
export function serializeDraft(fields: ThesisFields) {
  return JSON.stringify(fields);
}

export function parseDraft(raw: string | null): ThesisFields | null {
  if (!raw) {
    return null;
  }
  try {
    const parsed = JSON.parse(raw) as Partial<ThesisFields>;
    if (typeof parsed.view !== "string") {
      return null;
    }
    const list = (value: unknown) => (Array.isArray(value) ? (value as Point[]).filter((point) => typeof point?.text === "string") : []);
    return withEditorRows({ view: parsed.view, why: list(parsed.why), drivers: list(parsed.drivers), risks: list(parsed.risks), conds: list(parsed.conds) });
  } catch {
    return null;
  }
}

export function sectionsDone(fields: ThesisFields) {
  return [fields.view.trim().length > 0, filled(fields.why), filled(fields.drivers), filled(fields.risks), filled(fields.conds)];
}

export function filled(points: Point[]) {
  return points.some((point) => point.text.trim());
}

export function kept(points: Point[]) {
  return points.filter((point) => point.text.trim()).map((point) => ({ ...point, text: point.text.trim() }));
}

export function displayName(company: CompanyProfile) {
  return company.name.replace(/\s+Inc\.?$/i, "").trim() || company.name;
}

export function uid() {
  return Math.random().toString(36).slice(2, 10);
}

export function captureSnapshot(company: CompanyProfile, lines: StatementLine[]): ValuationSnapshot {
  const last = lines[lines.length - 1];
  const fcf = last?.cashFlow.freeCashFlow ?? null;
  const cap = company.quote?.marketCap ?? null;
  const price = company.quote?.price ?? null;
  const pe = currentPe(company, lines);
  const forward = company.financials?.forwardPe;
  return {
    price: formatPrice(price, company.currency ?? "USD"),
    pe: pe != null && pe > 0 ? `${pe.toFixed(1)}x` : null,
    forwardPe: forward != null && forward > 0 ? `${forward.toFixed(1)}x` : null,
    priceToFcf: cap != null && fcf != null && fcf > 0 ? `${(cap / fcf).toFixed(1)}x` : null,
    date: formatShortDate(new Date().toISOString()) ?? "",
  };
}

export function watchingNow(company: CompanyProfile, lines: StatementLine[], currency: string) {
  const last = lines[lines.length - 1];
  const previous = lines.length > 1 ? lines[lines.length - 2] : null;
  const revenueChange = previous ? growth(last?.income.revenue, previous.income.revenue) : null;
  const operating = last ? percentOf(last.income.operatingIncome, last.income.revenue) : null;
  const fcf = last?.cashFlow.freeCashFlow ?? null;
  const pe = currentPe(company, lines);
  return [
    { label: "Revenue growth", value: revenueChange == null ? null : signed(revenueChange) },
    { label: "Operating margin", value: operating == null ? null : `${operating.toFixed(1)}%` },
    { label: "Free cash flow", value: formatCompactMoney(fcf, currency) },
    { label: "P/E", value: pe != null && pe > 0 ? `${pe.toFixed(1)}x` : null },
  ].filter((item): item is { label: string; value: string } => item.value != null);
}

function currentPe(company: CompanyProfile, lines: StatementLine[]) {
  const reported = company.financials?.peRatio;
  if (reported != null && reported > 0) {
    return reported;
  }
  const last = lines[lines.length - 1];
  const price = company.quote?.price ?? null;
  const eps = last?.income.epsDiluted ?? last?.income.eps ?? null;
  return price != null && eps != null && eps > 0 ? price / eps : null;
}

export function buildInsights(lines: StatementLine[], currency: string): Insight[] {
  const first = lines[0];
  const last = lines[lines.length - 1];
  if (!first || !last || first === last) {
    return [];
  }
  const insights: Insight[] = [];
  const years = Math.max(1, lines.length - 1);
  const revenueGrowth = cagr(first.income.revenue, last.income.revenue, years);
  if (revenueGrowth != null) {
    insights.push({
      id: "revenue-cagr",
      text: `Revenue ${revenueGrowth >= 0 ? "grew" : "changed"} ${signed(revenueGrowth)} a year from ${first.label} to ${last.label}.`,
      area: "Growth",
      target: revenueGrowth >= 0 ? "why" : "risks",
    });
  }
  const startMargin = percentOf(first.income.grossProfit, first.income.revenue);
  const endMargin = percentOf(last.income.grossProfit, last.income.revenue);
  if (startMargin != null && endMargin != null && Math.abs(endMargin - startMargin) >= 1) {
    const wider = endMargin > startMargin;
    insights.push({
      id: "gross-margin",
      text: `Gross margin moved from ${startMargin.toFixed(1)}% to ${endMargin.toFixed(1)}%.`,
      area: "Profitability",
      target: wider ? "why" : "risks",
    });
  }
  const fcf = last.cashFlow.freeCashFlow;
  if (fcf != null) {
    insights.push({
      id: "fcf",
      text: `Free cash flow was ${formatCompactMoney(fcf, currency) ?? "reported"} in ${last.label}.`,
      area: "Profitability",
      target: fcf > 0 ? "why" : "risks",
    });
  }
  return insights.slice(0, 3);
}

function growth(current: number | null | undefined, previous: number | null | undefined) {
  if (current == null || previous == null || previous === 0) {
    return null;
  }
  return ((current - previous) / Math.abs(previous)) * 100;
}

function percentOf(numer: number | null | undefined, denom: number | null | undefined) {
  if (numer == null || denom == null || denom === 0) {
    return null;
  }
  return (numer / denom) * 100;
}

function cagr(first: number | null | undefined, last: number | null | undefined, years: number) {
  if (first == null || last == null || first <= 0 || last <= 0 || years <= 0) {
    return null;
  }
  return (Math.pow(last / first, 1 / years) - 1) * 100;
}

function signed(value: number) {
  const sign = value > 0 ? "+" : value < 0 ? "−" : "";
  return `${sign}${Math.abs(value).toFixed(1)}%`;
}

export const VERDICT_OPTIONS: { value: ReviewVerdict; label: string }[] = [
  { value: "STILL_VALID", label: "Still valid" },
  { value: "WATCHING", label: "Watching" },
  { value: "INVALIDATED", label: "Invalidated" },
];

export function verdictLabel(verdict: ReviewVerdict) {
  return VERDICT_OPTIONS.find((option) => option.value === verdict)?.label ?? verdict;
}

export function verdictDot(verdict: ReviewVerdict) {
  if (verdict === "INVALIDATED") {
    return "bg-[#B89A74]";
  }
  if (verdict === "WATCHING") {
    return "bg-[#7C828B]";
  }
  return "bg-[#8E9CE0]";
}
