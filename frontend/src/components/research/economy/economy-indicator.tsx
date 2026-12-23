"use client";

import Link from "next/link";
import { ArrowUpRight } from "lucide-react";
import { ResearchSkeleton } from "@/components/research/research-skeleton";
import { Button } from "@/components/ui/button";
import {
  canShowEconomyValue, countryPath, economyAvailability,
  type EconomyHistory, type EconomyIndicator, type EconomyItem, type EconomyObservation, type EconomyRange,
} from "@/lib/economy";
import type { ApiQuery } from "@/lib/use-api-query";
import { EconomyChart } from "./economy-chart";
import { economyConvention, economyLabel, indicatorCopy } from "./economy-content";
import { chartPeriods, formatEconomyDate, formatEconomyPeriod, formatEconomyValue, observationStatus, showObservation } from "./economy-series";

export function LatestReading({ indicator, point, compact = false }: { indicator: EconomyIndicator; point: EconomyObservation | null; compact?: boolean }) {
  if (!canShowEconomyValue(indicator.availability) || !showObservation(point)) {
    const availability = canShowEconomyValue(indicator.availability) ? "MISSING" : indicator.availability;
    return <p className="text-sm text-muted">{economyAvailability[availability]}</p>;
  }

  return (
    <div className="grid gap-1">
      <p className={`${compact ? "text-lg" : "text-[28px]"} leading-none font-semibold tracking-tight tabular-nums`}>{formatEconomyValue(point.value, point.unit)}</p>
      <p className="text-xs leading-relaxed text-muted">
        {formatEconomyPeriod(point.periodStart, point.frequency)} · {economyConvention(indicator)}
      </p>
      {(indicator.availability === "STALE" || point.availability === "STALE") && (
        <p className="text-xs text-muted">
          Last recorded data{indicator.lastSuccessfulSync && ` · Synced ${formatEconomyDate(indicator.lastSuccessfulSync)}`}
        </p>
      )}
      {point.status && observationStatus[point.status] && <p className="text-xs text-muted">{observationStatus[point.status]}</p>}
      {point.locallyRevised && <p className="text-xs text-muted">Revised since an earlier Sapio import</p>}
    </div>
  );
}

export function EconomySourceDetails({ indicator, point }: { indicator: EconomyIndicator; point: EconomyObservation | null }) {
  const reading = canShowEconomyValue(indicator.availability) && showObservation(point) ? point : null;
  const source = reading?.source ?? indicator.source;
  return (
    <details className="rounded-lg text-xs text-muted">
      <summary className="w-fit cursor-pointer rounded-sm py-1 font-semibold hover:text-foreground">Source and methodology</summary>
      <div className="mt-1 grid max-w-prose gap-1.5 leading-relaxed">
        <p>{source.attribution}</p>
        <p>Original producer · {source.producer}</p>
        {reading && <p>Accessed {formatEconomyDate(reading.retrievedAt)} · {formatEconomyPeriod(reading.periodStart, reading.frequency)}</p>}
        {reading?.publishedOn && <p>Published {formatEconomyDate(reading.publishedOn)}</p>}
        <p>{indicator.methodology}</p>
        <a href={source.url} className="inline-flex w-fit items-center gap-1 rounded-sm text-link hover:text-link-hover" target="_blank" rel="noreferrer">
          OECD series <ArrowUpRight size={12} aria-hidden="true" />
        </a>
      </div>
    </details>
  );
}

export type HistoryState = Pick<ApiQuery<EconomyHistory>, "data" | "loading" | "error" | "reload">;

function IndicatorHistory({ indicator, history, compact = false }: {
  indicator: EconomyIndicator; history: HistoryState; compact?: boolean;
}) {
  if (history.loading) return <ResearchSkeleton className={compact ? "h-12 w-full" : "h-[245px] w-full sm:h-[310px]"} />;
  if (history.error) return (
    <div className="flex flex-wrap items-center gap-2 text-xs text-muted" role="status">
      <p>History could not be loaded.</p>
      <Button variant="quiet" className="px-2.5 py-1" onClick={history.reload}>Try again</Button>
    </div>
  );
  const data = history.data;
  if (!data) return null;
  const periods = chartPeriods(data, indicator.frequency);
  if (!periods.some(({ value }) => value !== null)) return (
    <p className="text-xs text-muted">
      {canShowEconomyValue(data.availability) ? "No observations in this range." : economyAvailability[data.availability]}
    </p>
  );
  return (
    <>
      {!compact && data.availability === "STALE" && <p className="text-xs text-muted">Showing the last stored history.</p>}
      <EconomyChart periods={periods} frequency={indicator.frequency} unit={indicator.unit} label={economyLabel(indicator)} compact={compact} />
      {!compact && periods.some(({ value }) => value === null) && <p className="text-xs text-muted">Gaps mark periods without an observation.</p>}
    </>
  );
}

export function IndicatorCard({ code, item, history }: { code: string; item: EconomyItem; history: HistoryState }) {
  const { indicator, latest } = item;
  return (
    <article className="flex min-w-0 flex-col gap-3 rounded-2xl bg-card p-4 sm:p-5">
      <Link href={countryPath(code, indicator.id)} className="group flex items-center justify-between gap-2 rounded-sm text-sm font-semibold hover:text-link">
        {economyLabel(indicator)}
        <ArrowUpRight size={15} className="shrink-0 text-muted group-hover:text-link" aria-hidden="true" />
      </Link>
      <LatestReading indicator={indicator} point={latest} />
      {canShowEconomyValue(indicator.availability) && <IndicatorHistory indicator={indicator} history={history} compact />}
      <div className="mt-auto"><EconomySourceDetails indicator={indicator} point={latest} /></div>
    </article>
  );
}

export function IndicatorDetail({ code, item, history, years }: {
  code: string; item: EconomyItem; history: HistoryState; years: EconomyRange;
}) {
  const { indicator, latest } = item;
  const copy = indicatorCopy[indicator.id];
  return (
    <div className="grid gap-6">
      <section aria-label={indicator.name} className="grid min-w-0 gap-4 rounded-2xl bg-card p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="grid gap-2">
            <h2 className="text-sm font-semibold">{indicator.name}</h2>
            <LatestReading indicator={indicator} point={latest} />
          </div>
          <nav aria-label="Chart range" className="flex w-fit gap-1 rounded-lg bg-surface-inset p-1 text-xs">
            {(indicator.frequency === "ANNUAL" ? [3, 5] as const : [1, 3, 5] as const).map((range) => (
              <Link key={range} href={countryPath(code, indicator.id, range)} scroll={false}
                aria-current={years === range ? "true" : undefined}
                aria-label={`Past ${range} ${range === 1 ? "year" : "years"}`}
                className={`rounded-md px-2.5 py-1.5 font-semibold hover:text-foreground ${years === range ? "bg-surface-selected text-foreground" : "text-muted"}`}>
                {range}Y
              </Link>
            ))}
          </nav>
        </div>
        {canShowEconomyValue(indicator.availability) && <IndicatorHistory indicator={indicator} history={history} />}
        <EconomySourceDetails indicator={indicator} point={latest} />
      </section>
      <section className="grid max-w-prose gap-2">
        <h2 className="text-lg font-semibold">Understanding {economyLabel(indicator).toLowerCase()}</h2>
        <p className="text-sm leading-relaxed text-muted">{copy?.meaning ?? indicator.description}</p>
        <p className="text-sm leading-relaxed text-muted">{indicator.methodology} {copy?.interpretation}</p>
      </section>
    </div>
  );
}
