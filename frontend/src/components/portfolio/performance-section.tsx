"use client";

import { useMemo, useState } from "react";
import { formatCompactMoney } from "@/lib/instruments";
import {
  formatSignedMoney,
  formatSignedRatio,
  getPortfolioPerformance,
  signColor,
  type Performance,
} from "@/lib/portfolio";
import { useApiQuery } from "@/lib/use-api-query";

const RANGES = ["1M", "6M", "YTD", "1Y", "MAX"] as const;
type Range = (typeof RANGES)[number];

const MAX_POINTS = 260;
const DAY_MS = 86_400_000;

type Series = { t: number; v: number }[];

export function PerformanceSection({ version }: { version: number }) {
  // Each holding change bumps `version`, which reloads the series.
  const query = useApiQuery(`portfolio-performance:${version}`, (signal) => getPortfolioPerformance(signal), "Could not load performance.");
  const data: Performance | null = query.data ?? null;
  const loading = query.loading;
  const error = query.error;
  const [range, setRange] = useState<Range>("1Y");
  const [showBenchmark, setShowBenchmark] = useState(true);

  const chart = useMemo(() => (data ? buildChart(data, range, showBenchmark) : null), [data, range, showBenchmark]);

  if (data?.unavailableReason === "NO_HOLDINGS") {
    return null;
  }

  return (
    <section className="flex flex-col gap-4 border-t border-hairline pt-7">
      <div className="flex flex-wrap items-center gap-x-5 gap-y-3">
        <div className="flex items-baseline gap-3">
          <h2 className="text-[15px] font-medium text-secondary">Current positions at past prices</h2>
          {chart?.ok ? (
            <span className="text-[13px]" style={{ color: signColor(chart.change) }}>
              {formatSignedMoney(chart.change, data?.currency ?? null, 0)} · {formatSignedRatio(chart.changePercent)} · since {chart.since}
            </span>
          ) : null}
        </div>
        <div className="ml-auto flex flex-wrap items-center gap-3.5">
          {data?.benchmark ? (
            <button
              type="button"
              onClick={() => setShowBenchmark((value) => !value)}
              aria-pressed={showBenchmark}
              className="flex h-[30px] items-center gap-2 rounded-lg px-2.5 text-[13px] text-dim hover:text-foreground"
            >
              <span
                className="inline-block h-[13px] w-[13px] rounded-[4px] border-[1.5px] shadow-[inset_0_0_0_2px_var(--background)]"
                style={{ borderColor: showBenchmark ? "var(--sapio-link)" : "var(--sapio-surface-strong)", background: showBenchmark ? "var(--sapio-link)" : "transparent" }}
              />
              Compare with {data.benchmark.label}
            </button>
          ) : null}
          <div className="flex gap-0.5 rounded-[10px] bg-surface-inset p-[3px]">
            {RANGES.map((item) => (
              <button
                key={item}
                type="button"
                onClick={() => setRange(item)}
                aria-pressed={range === item}
                className={`h-7 rounded-lg px-[11px] text-[12.5px] ${
                  range === item ? "bg-surface-strong font-semibold text-foreground" : "font-medium text-soft hover:text-foreground"
                }`}
              >
                {item}
              </button>
            ))}
          </div>
        </div>
      </div>

      {loading ? (
        <div className="h-[200px] animate-pulse rounded-xl bg-card" aria-busy="true" />
      ) : error ? (
        <div className="flex h-[200px] flex-col items-center justify-center gap-3 rounded-xl bg-card text-center">
          <p className="text-[13.5px] text-muted">{error}</p>
          <button type="button" onClick={query.reload} className="text-[13px] font-medium text-link hover:text-link-hover">
            Try again
          </button>
        </div>
      ) : !chart || !chart.ok ? (
        <div className="flex h-[200px] items-center justify-center rounded-xl bg-card px-6 text-center text-[13.5px] text-muted">
          {chart?.message ?? "Performance is not available."}
        </div>
      ) : (
        <>
          <div className="grid grid-cols-[minmax(0,1fr)_56px] gap-3">
            <svg viewBox="0 0 1000 200" preserveAspectRatio="none" className="block h-[200px] w-full overflow-visible" role="img" aria-label="Value of your current positions over time">
              <line x1="0" y1="10" x2="1000" y2="10" stroke="var(--sapio-line)" vectorEffect="non-scaling-stroke" />
              <line x1="0" y1="100" x2="1000" y2="100" stroke="var(--sapio-line)" vectorEffect="non-scaling-stroke" />
              <line x1="0" y1="190" x2="1000" y2="190" stroke="var(--sapio-tooltip)" vectorEffect="non-scaling-stroke" />
              <path d={`${chart.line} L1000 190 L0 190 Z`} fill="var(--sapio-link)" fillOpacity={0.06} />
              {chart.bench ? (
                <path d={chart.bench} fill="none" stroke="var(--sapio-faint)" strokeWidth="1.3" strokeDasharray="4 4" vectorEffect="non-scaling-stroke" />
              ) : null}
              <path d={chart.line} fill="none" stroke="var(--sapio-link)" strokeWidth="1.8" strokeLinejoin="round" vectorEffect="non-scaling-stroke" />
            </svg>
            <div className="-mt-1.5 flex h-[200px] flex-col justify-between text-[11.5px] text-faint">
              {chart.yLabels.map((label, i) => (
                <span key={i}>{label}</span>
              ))}
            </div>
          </div>
          <div className="grid grid-cols-[minmax(0,1fr)_56px] gap-3 -mt-1.5">
            <div className="flex justify-between text-[11.5px] text-faint">
              {chart.xLabels.map((label, i) => (
                <span key={i}>{label}</span>
              ))}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-x-5 gap-y-2 text-[12px] text-subtle">
            <span className="flex items-center gap-2">
              <span className="h-0.5 w-3.5 rounded-[1px] bg-link" />
              Current positions at past prices
            </span>
            {chart.bench && data?.benchmark ? (
              <span className="flex items-center gap-2">
                <span className="w-3.5 border-t-[1.5px] border-dashed border-faint" />
                {data.benchmark.label} · rebased to your starting value · {formatSignedRatio(chart.benchChangePercent)}
              </span>
            ) : null}
          </div>
          <p className="text-[12px] leading-relaxed text-faint">
            Derived from today’s share counts and past closing prices, price only. It is not your account history: buys, sales, dividends and cash added are not included.
            {data && data.excludedSymbols.length > 0 ? ` Not included, no price history: ${data.excludedSymbols.join(", ")}.` : ""}
          </p>
        </>
      )}
    </section>
  );
}

type Chart =
  | { ok: false; message: string }
  | {
      ok: true;
      line: string;
      bench: string | null;
      change: number;
      changePercent: number | null;
      benchChangePercent: number | null;
      since: string;
      yLabels: string[];
      xLabels: string[];
    };

function buildChart(data: Performance, range: Range, withBenchmark: boolean): Chart {
  if (data.unavailableReason === "MIXED_CURRENCIES") {
    return { ok: false, message: "Performance isn’t shown because your holdings use more than one currency, and Quantora doesn’t convert currencies." };
  }
  if (data.unavailableReason === "NO_PRICE_HISTORY" || data.points.length === 0) {
    return { ok: false, message: "Price history isn’t available for your holdings right now." };
  }

  const all: Series = data.points.map((point) => ({ t: toTime(point.date), v: point.value }));
  const cutoff = rangeStart(all[all.length - 1].t, range);
  const series = all.filter((point) => point.t >= cutoff);
  if (series.length < 2) {
    return { ok: false, message: "Not enough price history for this range yet." };
  }

  const t0 = series[0].t;
  const t1 = series[series.length - 1].t;
  const start = series[0].v;
  const end = series[series.length - 1].v;

  let bench: Series | null = null;
  if (withBenchmark && data.benchmark && start > 0) {
    const points = data.benchmark.points.map((point) => ({ t: toTime(point.date), v: point.close })).sort((a, b) => a.t - b.t);
    const base = [...points].reverse().find((point) => point.t <= t0) ?? points.find((point) => point.t >= t0);
    const inRange = points.filter((point) => point.t >= t0 && point.t <= t1);
    if (base && base.v > 0 && inRange.length >= 2) {
      bench = inRange.map((point) => ({ t: point.t, v: (start * point.v) / base.v }));
    }
  }

  const values = bench ? series.concat(bench).map((point) => point.v) : series.map((point) => point.v);
  let lo = Math.min(...values);
  let hi = Math.max(...values);
  const pad = (hi - lo) * 0.08 || Math.max(hi * 0.02, 1);
  lo -= pad;
  hi += pad;

  const span = Math.max(t1 - t0, DAY_MS);
  const x = (t: number) => (((t - t0) / span) * 1000).toFixed(1);
  const y = (v: number) => (190 - ((v - lo) / (hi - lo)) * 180).toFixed(1);
  const path = (points: Series) =>
    downsample(points)
      .map((point, i) => `${i ? "L" : "M"}${x(point.t)} ${y(point.v)}`)
      .join(" ");

  const currency = data.currency;
  const label = (v: number) => formatCompactMoney(v, currency ?? undefined) ?? String(Math.round(v));
  const long = t1 - t0 > 300 * DAY_MS;

  return {
    ok: true,
    line: path(series),
    bench: bench ? path(bench) : null,
    change: end - start,
    changePercent: start > 0 ? (end - start) / start : null,
    benchChangePercent: bench && bench[0].v > 0 ? (bench[bench.length - 1].v - bench[0].v) / bench[0].v : null,
    since: new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", year: "numeric", timeZone: "UTC" }).format(t0),
    yLabels: [label(hi), label((hi + lo) / 2), label(lo)],
    xLabels: [t0, t0 + (t1 - t0) / 2, t1].map((t) => formatDate(t, long)),
  };
}

function rangeStart(last: number, range: Range) {
  const date = new Date(last);
  switch (range) {
    case "1M":
      return Date.UTC(date.getUTCFullYear(), date.getUTCMonth() - 1, date.getUTCDate());
    case "6M":
      return Date.UTC(date.getUTCFullYear(), date.getUTCMonth() - 6, date.getUTCDate());
    case "YTD":
      return Date.UTC(date.getUTCFullYear(), 0, 1);
    case "1Y":
      return Date.UTC(date.getUTCFullYear() - 1, date.getUTCMonth(), date.getUTCDate());
    case "MAX":
      return Number.NEGATIVE_INFINITY;
  }
}

function downsample(points: Series) {
  if (points.length <= MAX_POINTS) {
    return points;
  }
  const step = Math.ceil(points.length / MAX_POINTS);
  const sampled = points.filter((_, i) => i % step === 0);
  if (sampled[sampled.length - 1] !== points[points.length - 1]) {
    sampled.push(points[points.length - 1]);
  }
  return sampled;
}

function toTime(date: string) {
  return Date.parse(`${date}T00:00:00Z`);
}

function formatDate(t: number, long: boolean) {
  return new Intl.DateTimeFormat("en-US", long ? { month: "short", year: "numeric", timeZone: "UTC" } : { month: "short", day: "numeric", timeZone: "UTC" }).format(t);
}
