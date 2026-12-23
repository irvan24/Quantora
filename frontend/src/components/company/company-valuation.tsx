"use client";

import { AskAboutRatio } from "./ask-about-ratio";
import type { MouseEvent, ReactNode } from "react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { Info } from "lucide-react";
import { useCompany } from "@/components/company/company-context";
import { CompanyContentSkeleton } from "@/components/company/company-skeleton";
import {
  formatPrice,
  formatRatioPercent,
  getCompanyStatements,
  getInstrumentPrices,
  instrumentFinancialsPath,
  type CompanyProfile,
  type PricePoint,
  type StatementLine,
} from "@/lib/instruments";
import { formatShortDate } from "@/lib/format";
import { useApiQuery } from "@/lib/use-api-query";
import { CompanyFilingSources } from "./company-filing-sources";

const INFO: Record<string, { title: string; text: string }> = {
  pe: { title: "P/E ratio", text: "Share price divided by earnings per share. Snapshot uses trailing twelve months when the provider sends it." },
  margin: { title: "Operating margin", text: "Operating income divided by revenue for the same reporting period." },
  pfcf: { title: "Price / free cash flow", text: "Market value divided by free cash flow. History uses the fiscal-year figure and the price at year-end." },
  ev: { title: "EV / EBITDA", text: "Enterprise value — market value plus debt, minus cash — divided by operating profit before depreciation." },
  peg: { title: "PEG ratio", text: "Fiscal-year P/E divided by the annual EPS growth rate over the years shown. It is hidden when earnings did not grow." },
  cagr: { title: "CAGR", text: "Average annual growth rate between the first and last fiscal year in the series." },
};

type MetricKey = "pe" | "pfcf" | "ev";

const METRICS: { key: MetricKey; label: string; short: string }[] = [
  { key: "pe", label: "P/E", short: "P/E" },
  { key: "pfcf", label: "Price / FCF", short: "P/FCF" },
  { key: "ev", label: "EV / EBITDA", short: "EV/EBITDA" },
];

export function CompanyValuation() {
  const company = useCompany();
  const data = useApiQuery(
    `valuation:${company.symbol}`,
    async (signal) => {
      const [statements, series] = await Promise.all([
        getCompanyStatements(company.symbol, "ANNUAL", signal),
        getInstrumentPrices(company.symbol, signal).catch(() => [] as PricePoint[]),
      ]);
      return { lines: statements.lines, prices: series };
    },
    "Could not load valuation data.",
  );
  const lines = useMemo(() => data.data?.lines ?? [], [data.data]);
  const prices = useMemo(() => data.data?.prices ?? [], [data.data]);
  const [metric, setMetric] = useState<MetricKey>("pe");
  const [hover, setHover] = useState<number | null>(null);
  const [info, setInfo] = useState<{ key: string; x: number; y: number } | null>(null);

  const history = useMemo(() => yearPoints(lines, prices, company.quote?.marketCap ?? null), [lines, prices, company]);
  const available = METRICS.filter((item) => history.filter((point) => point[item.key] != null).length >= 2);
  const active = available.some((item) => item.key === metric) ? metric : available[0]?.key ?? "pe";
  const series = history.filter((point) => point[active] != null);
  const values = series.map((point) => point[active] as number);
  const latest = series[series.length - 1];
  const average = values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null;
  const low = values.length ? Math.min(...values) : null;
  const high = values.length ? Math.max(...values) : null;
  const current = values[values.length - 1] ?? null;
  const diff = average != null && average !== 0 && current != null ? (current / average - 1) * 100 : null;

  const displayName = company.name.replace(/\s+Inc\.?$/i, "").trim() || company.name;
  const price = company.quote?.price ?? null;
  const currency = company.currency ?? "USD";
  const asOf = formatShortDate(company.quote?.asOf);
  const snapshot = snapshotCards(company, lines);
  const latestEps = lines[lines.length - 1]?.income.epsDiluted ?? lines[lines.length - 1]?.income.eps ?? null;
  const fiscalPe = price != null && latestEps != null && latestEps > 0 ? price / latestEps : null;
  const growth = growthView(lines, fiscalPe);
  const infoCard = info ? INFO[info.key] : null;
  const chart = values.length >= 2 ? chartGeometry(values) : null;
  const hoverIndex = hover != null && hover < series.length ? hover : null;

  function showInfo(key: string, event: MouseEvent<HTMLButtonElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    setInfo({ key, x: box.right + 10, y: box.top - 8 });
  }

  if (data.loading) {
    return <CompanyContentSkeleton />;
  }
  if (data.error) {
    return <p className="text-[15px] text-dim">{data.error}</p>;
  }

  return (
    <>
      <div className="flex flex-wrap items-end gap-x-6 gap-y-3">
        <div className="min-w-0 flex-[1_1_360px]">
          <h2 className="text-[22px] font-normal tracking-[-0.015em] text-foreground">Valuation</h2>
          <p className="mt-1.5 max-w-[62ch] text-sm text-dim">
            Review {displayName}’s earnings and operating margin. Price-based comparisons require market data.
          </p>
        </div>
        <span className="text-xs text-subtle">
          {asOf ? `As of ${asOf}` : price == null ? "Price unavailable" : "Latest price"}
          {price != null ? ` · ${formatPrice(price, currency)}` : ""}
        </span>
      </div>

      <CompanyFilingSources periods={lines.slice(-1).map((line) => line.evidence)} />

      {snapshot.length > 0 ? (
        <section className="rounded-2xl bg-card px-0 py-[22px]">
          <div className="flex flex-wrap items-baseline gap-3 px-7">
            <h3 className="text-[15px] font-semibold text-foreground">Valuation snapshot</h3>
            {snapshot.every((card) => card.key === "margin") ? <span className="text-[12.5px] text-subtle">Price-based multiples unavailable</span> : null}
          </div>
          <div className="mt-[18px] grid grid-cols-[repeat(auto-fit,minmax(180px,1fr))] gap-y-[18px]">
            {snapshot.map((card, index) => (
              <div key={card.key} className={`min-w-0 px-5 sm:px-7 ${index > 0 ? "sm:border-l sm:border-line" : ""}`}>
                <div className="flex items-center gap-1.5 text-[13px] text-muted">
                  {card.label}
                  <AskAboutRatio label={card.label} />
                  <TipButton label={card.label} onEnter={(event) => showInfo(card.key, event)} onLeave={() => setInfo(null)} />
                </div>
                <div className="mt-2 text-[26px] font-light tracking-[-0.02em] text-foreground">{card.value}</div>
                <div className="mt-1 text-xs text-subtle">{card.basis}</div>
              </div>
            ))}
          </div>
        </section>
      ) : (
        <p className="text-[15px] text-dim">Valuation multiples appear once a price and a filed earnings figure are both available.</p>
      )}

      {chart && latest ? (
        <section className="rounded-2xl bg-card px-4 py-6 sm:px-7">
          <div className="flex flex-wrap items-center gap-x-5 gap-y-3">
            <div className="min-w-0 flex-[1_1_280px]">
              <h3 className="text-[15px] font-semibold text-foreground">Valuation history</h3>
              <span className="text-[12.5px] text-subtle">fiscal year-end multiple, using that year’s price</span>
            </div>
            <Seg>
              {available.map((item) => (
                <SegBtn key={item.key} active={item.key === active} onClick={() => { setMetric(item.key); setHover(null); }}>
                  {item.label}
                </SegBtn>
              ))}
            </Seg>
          </div>
          <div className="mt-[22px] flex flex-wrap items-end gap-x-12 gap-y-5">
            <div>
              <div className="flex items-center gap-2 text-[12.5px] text-muted">
                <span className="h-0.5 w-2.5 rounded-sm bg-link" />
                {latest.label} {METRICS.find((item) => item.key === active)?.short}
              </div>
              <div className="mt-1.5 text-[32px] font-light tracking-[-0.02em] text-foreground">{multiple(current)}</div>
            </div>
            <div>
              <div className="flex items-center gap-2 text-[12.5px] text-muted">
                <span className="w-2.5 border-t border-dashed border-dim" />
                {series.length}Y average
              </div>
              <div className="mt-1.5 text-[32px] font-light tracking-[-0.02em] text-secondary">{multiple(average)}</div>
            </div>
            <div className="pb-1.5">
              <div className="text-[12.5px] text-subtle">{series.length}Y range</div>
              <div className="mt-1 text-sm text-muted">
                {multiple(low)} – {multiple(high)}
              </div>
            </div>
            {diff != null ? (
              <div className="pb-1.5 text-[12.5px] text-soft sm:ml-auto">
                {Math.abs(diff).toFixed(0)}% {diff >= 0 ? "above" : "below"} its {series.length}-year average
              </div>
            ) : null}
          </div>
          <div
            className="relative mt-[22px] h-[240px] pr-12"
            onMouseMove={(event) => {
              const box = event.currentTarget.getBoundingClientRect();
              const index = Math.max(0, Math.min(series.length - 1, Math.round(((event.clientX - box.left) / Math.max(box.width - 48, 1)) * (series.length - 1))));
              setHover(index);
            }}
            onMouseLeave={() => setHover(null)}
          >
            <svg viewBox="0 0 1000 260" preserveAspectRatio="none" width="100%" height="240" className="block overflow-visible">
              {chart.ticks.map((tick) => (
                <line key={tick} x1="0" x2="1000" y1={chart.y(tick)} y2={chart.y(tick)} stroke="var(--sapio-line)" />
              ))}
              <path d={`${chart.line} L1000 250 L0 250 Z`} fill="var(--sapio-link)" fillOpacity={0.07} />
              {average != null ? <line x1="0" x2="1000" y1={chart.y(average)} y2={chart.y(average)} stroke="var(--sapio-dim)" strokeWidth="1.25" strokeDasharray="5 5" /> : null}
              <path d={chart.line} fill="none" stroke="var(--sapio-link)" strokeWidth="1.9" strokeLinejoin="round" />
            </svg>
            {average != null ? (
              <div className="pointer-events-none absolute left-0 bg-card pr-1.5 text-[11px] text-muted" style={{ top: `calc(${chart.top(average)}% - 20px)` }}>
                Avg {multiple(average)}
              </div>
            ) : null}
            <span className="pointer-events-none absolute h-2.5 w-2.5 rounded-full bg-link shadow-[0_0_0_3px_var(--sapio-card)]" style={{ left: "100%", top: `${chart.top(current ?? 0)}%`, margin: "-5px 0 0 -5px" }} />
            {hoverIndex != null ? (
              <>
                <span className="pointer-events-none absolute top-0 bottom-0 w-px bg-surface-strong" style={{ left: `${(hoverIndex / (series.length - 1)) * 100}%` }} />
                <span className="pointer-events-none absolute h-2.5 w-2.5 rounded-full bg-foreground shadow-[0_0_0_3px_var(--sapio-card)]" style={{ left: `${(hoverIndex / (series.length - 1)) * 100}%`, top: `${chart.top(values[hoverIndex])}%`, margin: "-5px 0 0 -5px" }} />
                <div
                  className="pointer-events-none absolute -top-1.5 rounded-lg bg-tooltip px-2.5 py-1.5 text-xs whitespace-nowrap shadow-[0_8px_24px_rgba(0,0,0,0.4)] sapio-light:shadow-sm"
                  style={{ left: `${(hoverIndex / (series.length - 1)) * 100}%`, transform: hoverIndex > series.length * 0.8 ? "translateX(-100%)" : hoverIndex < 1 ? "none" : "translateX(-50%)" }}
                >
                  <span className="text-dim">{series[hoverIndex].label}</span>
                  <span className="ml-2.5 font-semibold text-foreground">{multiple(values[hoverIndex])}</span>
                </div>
              </>
            ) : null}
            {chart.ticks.map((tick) => (
              <div key={tick} className="absolute right-0 text-[11.5px] text-subtle" style={{ top: `calc(${chart.top(tick)}% - 8px)` }}>
                {tick.toFixed(0)}x
              </div>
            ))}
          </div>
          <div className="relative mt-2.5 mr-12 h-3.5">
            {series.map((point, index) => (
              <span key={point.date} className="absolute -translate-x-1/2 text-[11px] whitespace-nowrap text-subtle" style={{ left: `${series.length === 1 ? 0 : (index / (series.length - 1)) * 100}%` }}>
                {point.label}
              </span>
            ))}
          </div>
        </section>
      ) : null}

      {growth ? (
        <section className="rounded-2xl bg-card px-5 py-6 sm:px-7">
          <div className="flex flex-wrap items-baseline gap-3">
            <h3 className="text-[15px] font-semibold text-foreground">Valuation vs growth</h3>
            <span className="text-[12.5px] text-subtle">a multiple reads differently depending on how fast earnings grow</span>
          </div>
          <div className="mt-5 flex flex-wrap items-center gap-x-6 gap-y-4">
            <div className="min-w-[110px]">
              <div className="text-[12.5px] text-muted">P/E · latest fiscal year</div>
              <div className="mt-1.5 text-2xl font-light tracking-[-0.015em] text-foreground">{multiple(growth.pe)}</div>
            </div>
            <span className="pt-4 text-lg font-light text-faint">÷</span>
            <div className="min-w-[150px]">
              <div className="flex items-center gap-1.5 text-[12.5px] text-muted">
                EPS growth · {growth.spanYears}Y CAGR
                <TipButton label="CAGR" onEnter={(event) => showInfo("cagr", event)} onLeave={() => setInfo(null)} />
              </div>
              <div className="mt-1.5 text-2xl font-light tracking-[-0.015em] text-foreground">{signedPercent(growth.epsCagr)}</div>
            </div>
            {growth.peg != null ? (
              <>
                <span className="pt-4 text-lg font-light text-faint">=</span>
                <div className="min-w-[110px] rounded-[10px] bg-link/9 px-4 py-2.5">
                  <div className="flex items-center gap-1.5 text-[12.5px] text-secondary">
                    PEG ratio
                    <AskAboutRatio label="PEG ratio" />
                    <TipButton label="PEG ratio" onEnter={(event) => showInfo("peg", event)} onLeave={() => setInfo(null)} />
                  </div>
                  <div className="mt-1.5 text-2xl font-light tracking-[-0.015em] text-foreground">{growth.peg.toFixed(2)}</div>
                </div>
              </>
            ) : (
              <p className="max-w-[28ch] text-[12.5px] text-subtle">PEG stays hidden when earnings did not grow over this span.</p>
            )}
            {growth.revenueCagr != null ? (
              <div className="min-w-[150px] border-l border-edge pl-7">
                <div className="text-[12.5px] text-muted">Revenue growth · {growth.spanYears}Y CAGR</div>
                <div className="mt-1.5 text-2xl font-light tracking-[-0.015em] text-foreground">{signedPercent(growth.revenueCagr)}</div>
              </div>
            ) : null}
            <div className="pt-4 text-xs text-subtle sm:ml-auto">{growth.span}</div>
          </div>
        </section>
      ) : null}

      <div className="flex justify-center">
        <Link href={instrumentFinancialsPath(company.symbol)} className="inline-flex h-9 items-center rounded-[9px] border border-edge px-4 text-[13px] font-medium text-secondary hover:bg-surface-raised hover:text-foreground">
          See financial statements
        </Link>
      </div>
      <div className="flex flex-wrap gap-x-6 gap-y-2 text-[12.5px] text-subtle">
        <span>Quantora shows valuation evidence. It doesn’t estimate fair value or rate the stock.</span>
        <span className="ml-auto">{price == null ? "Market data unavailable" : "Market data may be delayed"} · {currency}</span>
      </div>
      {infoCard ? (
        <div className="pointer-events-none fixed z-50 w-[250px] rounded-[10px] bg-tooltip px-3 py-2.5 shadow-[0_12px_32px_rgba(0,0,0,0.45)] sapio-light:shadow-sm" style={{ left: Math.min(info!.x, globalThis.innerWidth - 270), top: info!.y }}>
          <div className="text-[12.5px] font-semibold text-foreground">{infoCard.title}</div>
          <div className="mt-1 text-[12.5px] leading-snug text-muted">{infoCard.text}</div>
        </div>
      ) : null}
    </>
  );
}

function snapshotCards(company: CompanyProfile, lines: StatementLine[]) {
  const latest = lines[lines.length - 1];
  const financials = company.financials;
  const marketCap = company.quote?.marketCap ?? null;
  const price = company.quote?.price ?? null;
  const eps = latest?.income.epsDiluted ?? latest?.income.eps ?? null;
  const cards: { key: string; label: string; value: string; basis: string; raw: number | null }[] = [];
  const reportedPe = financials?.peRatio != null && financials.peRatio > 0 ? financials.peRatio : null;
  const pe = reportedPe ?? (price != null && eps != null && eps > 0 ? price / eps : null);
  if (pe != null) {
    cards.push({
      key: "pe",
      label: "P/E ratio",
      value: multiple(pe),
      basis: reportedPe != null ? (financials?.ratioPeriod ?? "Reported P/E") : latest ? `Today’s price / ${latest.label} earnings` : "Latest filing",
      raw: pe,
    });
  }
  const margin = formatRatioPercent(financials?.operatingMargin);
  if (margin != null) {
    cards.push({ key: "margin", label: "Operating margin", value: margin, basis: financials?.ratioPeriod ?? "Reported margin", raw: financials?.operatingMargin ?? null });
  }
  const fcf = latest?.cashFlow.freeCashFlow ?? null;
  if (marketCap != null && fcf != null && fcf > 0) {
    cards.push({
      key: "pfcf",
      label: "Price / FCF",
      value: multiple(marketCap / fcf),
      basis: latest ? `Today’s value / ${latest.label} free cash flow` : "Latest free cash flow",
      raw: marketCap / fcf,
    });
  }
  const ebitda = latest?.income.ebitda ?? null;
  if (marketCap != null && ebitda != null && ebitda > 0 &&
      latest?.balance.totalDebt != null && latest.balance.cashAndInvestments != null) {
    const enterprise = marketCap + latest.balance.totalDebt - latest.balance.cashAndInvestments;
    if (enterprise > 0) {
      cards.push({
        key: "ev",
        label: "EV / EBITDA",
        value: multiple(enterprise / ebitda),
        basis: `Today’s value, ${latest.label} debt, cash and EBITDA`,
        raw: enterprise / ebitda,
      });
    }
  }
  return cards;
}

function growthView(lines: StatementLine[], pe: number | null) {
  const earnings = lines.filter((line) => (line.income.epsDiluted ?? line.income.eps ?? 0) > 0);
  if (earnings.length < 2) {
    return null;
  }
  const first = earnings[0];
  const last = earnings[earnings.length - 1];
  const years = Math.max(1, earnings.length - 1);
  const epsCagr = cagr(first.income.epsDiluted ?? first.income.eps, last.income.epsDiluted ?? last.income.eps, years);
  const revenueCagr = cagr(first.income.revenue, last.income.revenue, years);
  if (epsCagr == null && revenueCagr == null) {
    return null;
  }
  const peg = pe != null && epsCagr != null && epsCagr > 0 ? pe / epsCagr : null;
  return {
    pe,
    epsCagr,
    revenueCagr,
    peg,
    spanYears: years,
    span: `${first.label} → ${last.label}`,
  };
}

function yearPoints(lines: StatementLine[], prices: PricePoint[], reportedCap: number | null) {
  const draft = lines.flatMap((line) => {
    const price = priceOn(line.date, prices);
    const year = line.fiscalYear;
    if (price == null || year == null) {
      return [];
    }
    const shares = line.income.dilutedShares;
    const cap = shares != null && shares > 0 ? price * shares : null;
    return [{ line, price, year, cap }];
  });
  const scale = shareScale(draft[draft.length - 1]?.cap ?? null, reportedCap);
  return draft.map(({ line, price, year, cap }) => {
    const marketCap = cap == null || scale == null ? null : cap * scale;
    const eps = line.income.epsDiluted ?? line.income.eps;
    const ebitda = line.income.ebitda;
    const fcf = line.cashFlow.freeCashFlow;
    const { totalDebt, cashAndInvestments } = line.balance;
    const enterprise = marketCap == null || totalDebt == null || cashAndInvestments == null
      ? null : marketCap + totalDebt - cashAndInvestments;
    return {
      year,
      date: line.date,
      label: `FY${year}`,
      pe: eps != null && eps > 0 ? price / eps : null,
      pfcf: marketCap != null && fcf != null && fcf > 0 ? marketCap / fcf : null,
      ev: enterprise != null && enterprise > 0 && ebitda != null && ebitda > 0 ? enterprise / ebitda : null,
    };
  });
}

function shareScale(computedCap: number | null, reportedCap: number | null) {
  if (computedCap == null || computedCap <= 0 || reportedCap == null || reportedCap <= 0) {
    return computedCap == null ? null : 1;
  }
  const ratio = computedCap / reportedCap;
  if (ratio > 0.2 && ratio < 5) {
    return 1;
  }
  return null;
}

function priceOn(date: string, prices: PricePoint[]) {
  let close: number | null = null;
  for (const point of prices) {
    if (point.date <= date) {
      close = point.close;
    } else {
      break;
    }
  }
  return close;
}

function chartGeometry(values: number[]) {
  const min = Math.min(...values);
  const max = Math.max(...values);
  const step = max - min > 20 ? 10 : 5;
  const low = Math.max(0, Math.floor((min - 1) / step) * step);
  const high = Math.ceil((max + 1) / step) * step || low + step;
  const ticks: number[] = [];
  for (let tick = low; tick <= high + 1e-9; tick += step) {
    ticks.push(tick);
  }
  const y = (value: number) => 250 - ((value - low) / (high - low || 1)) * 240;
  const line = values.map((value, index) => `${index ? "L" : "M"}${(values.length === 1 ? 0 : (index / (values.length - 1)) * 1000).toFixed(1)} ${y(value).toFixed(1)}`).join(" ");
  return { ticks, y, line, top: (value: number) => (y(value) / 260) * 100 };
}

function cagr(first: number | null, last: number | null, years: number) {
  if (first == null || last == null || first <= 0 || last <= 0 || years <= 0) {
    return null;
  }
  return (Math.pow(last / first, 1 / years) - 1) * 100;
}

function multiple(value: number | null) {
  if (value == null || !Number.isFinite(value)) {
    return "—";
  }
  return `${value.toFixed(1)}x`;
}

function signedPercent(value: number | null) {
  if (value == null || !Number.isFinite(value)) {
    return "—";
  }
  const sign = value > 0 ? "+" : value < 0 ? "−" : "";
  return `${sign}${Math.abs(value).toFixed(1)}%`;
}

function TipButton({ label, onEnter, onLeave }: { label: string; onEnter: (event: MouseEvent<HTMLButtonElement>) => void; onLeave: () => void }) {
  return (
    <button type="button" className="text-faint hover:text-link" aria-label={label} onMouseEnter={onEnter} onMouseLeave={onLeave}>
      <Info size={13} strokeWidth={1.8} />
    </button>
  );
}

function Seg({ children }: { children: ReactNode }) {
  return <div className="flex gap-0.5 rounded-[9px] bg-surface-inset p-0.5">{children}</div>;
}

function SegBtn({ active, onClick, children }: { active: boolean; onClick: () => void; children: ReactNode }) {
  return (
    <button type="button" onClick={onClick} className={`h-7 rounded-[7px] px-3 text-[12.5px] whitespace-nowrap ${active ? "bg-surface-strong font-semibold text-foreground" : "font-medium text-soft hover:text-foreground"}`}>
      {children}
    </button>
  );
}
