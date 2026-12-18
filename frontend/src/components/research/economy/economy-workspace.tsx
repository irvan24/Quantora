"use client";

import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { useState } from "react";
import { ResearchSkeleton } from "@/components/research/research-skeleton";
import { Button } from "@/components/ui/button";
import {
  canShowEconomyValue, countryPath, economyAvailability, getEconomyHistory,
  getEconomyOverview, type EconomyHistory, type EconomyItem, type EconomyRange,
} from "@/lib/economy";
import { useApiQuery } from "@/lib/use-api-query";
import { countryGeography, economyGroups, economyLabel } from "./economy-content";
import { useEconomyDirectory } from "./economy-directory";
import { IndicatorDetail } from "./economy-indicator";
import { CountryOverview } from "./economy-overview";
import { economyWindow } from "./economy-series";

function CountryIndicator({ code, item, years, loadHistory }: {
  code: string; item: EconomyItem; years: EconomyRange;
  loadHistory: (item: EconomyItem, years: EconomyRange, signal: AbortSignal) => Promise<EconomyHistory>;
}) {
  const { indicator } = item;
  const range = indicator.frequency === "ANNUAL" && years === 1 ? 5 : years;
  const history = useApiQuery(
    canShowEconomyValue(indicator.availability) ? `${code}:${indicator.id}:${range}:${indicator.lastSuccessfulSync}` : null,
    (signal) => loadHistory(item, range, signal),
  );
  const restriction = history.data?.availability;
  const visible = restriction === "NOT_LICENSED" || restriction === "UNSUPPORTED"
    ? { indicator: { ...indicator, availability: restriction }, latest: null } : item;
  return <IndicatorDetail code={code} item={visible} history={history} years={range} />;
}

function workspaceLink(active: boolean) {
  return `rounded-lg px-3 py-2 text-sm font-semibold hover:bg-surface-hover hover:text-foreground ${active
    ? "bg-surface-selected text-foreground" : "text-muted"}`;
}

export function EconomyWorkspace({ code, indicatorId, years }: { code: string; indicatorId?: string; years: EconomyRange }) {
  const [cache] = useState<Map<string, EconomyHistory>>(() => new Map());
  const countries = useEconomyDirectory();
  const country = countries.data?.find((entry) => entry.code === code);
  const overview = useApiQuery(country ? `economy-overview:${code}` : null, (signal) => getEconomyOverview(code, signal));
  const items = overview.data?.indicators ?? [];
  const geography = countryGeography[code];
  const viewingIndicators = indicatorId != null;
  const selected = items.find(({ indicator }) => indicator.id === indicatorId) ?? items[0];

  async function loadHistory(item: EconomyItem, range: EconomyRange, signal: AbortSignal) {
    const { indicator } = item;
    const { from, to } = economyWindow(range, indicator.frequency, new Date().toISOString().slice(0, 10));
    const key = `${code}:${indicator.id}:${from}:${to}:${indicator.lastSuccessfulSync}`;
    const existing = cache.get(key);
    if (existing) return existing;
    const response = await getEconomyHistory(code, indicator.id, from, to, signal);
    signal.throwIfAborted();
    if (response.availability === "NOT_LICENSED" || response.availability === "UNSUPPORTED") {
      cache.clear();
      overview.reload();
    } else if (canShowEconomyValue(response.availability)) {
      cache.set(key, response);
    }
    return response;
  }

  return (
    <div className="grid gap-6 sm:gap-7">
      <Link href="/research/economy#countries" className="inline-flex w-fit items-center gap-1.5 rounded-sm text-sm font-semibold text-muted hover:text-foreground">
        <ArrowLeft size={15} aria-hidden="true" /> Economy
      </Link>
      {countries.loading && <ResearchSkeleton className="h-14 w-52" />}
      {countries.error && (
        <div className="flex flex-wrap items-center gap-3 text-sm text-muted" role="status">
          <p>Country availability could not be loaded.</p>
          <Button variant="quiet" className="px-3 py-1.5" onClick={countries.reload}>Try again</Button>
        </div>
      )}
      {!countries.loading && !countries.error && !country && <p className="text-sm text-muted">This country workspace is unavailable.</p>}
      {country && (
        <>
          <header className="flex items-center gap-3">
            {geography && <span aria-hidden="true" className="grid size-12 shrink-0 place-items-center rounded-xl bg-surface-raised text-[25px]">{geography.flag}</span>}
            <div className="min-w-0">
              <h1 className="text-2xl font-semibold tracking-tight sm:text-[28px]">{country.name}</h1>
              {geography && <p className="text-sm text-muted">{geography.region}</p>}
            </div>
          </header>
          {items.length > 0 && (
            <nav aria-label="Country workspace" className="flex gap-1">
              <Link href={countryPath(code)} aria-current={!viewingIndicators ? "page" : undefined} className={workspaceLink(!viewingIndicators)}>Overview</Link>
              <Link href={countryPath(code, selected.indicator.id, years)} aria-current={viewingIndicators ? "page" : undefined} className={workspaceLink(viewingIndicators)}>Indicators</Link>
            </nav>
          )}
          {overview.loading && (
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4" aria-label="Loading country indicators" role="status">
              {["gdp", "prices", "labor", "yield"].map((item) => <ResearchSkeleton key={item} className="h-36 w-full" />)}
            </div>
          )}
          {overview.error && (
            <div className="flex flex-wrap items-center gap-3 text-sm text-muted" role="status">
              <p>Country indicators could not be loaded.</p>
              <Button variant="quiet" className="px-3 py-1.5" onClick={overview.reload}>Try again</Button>
            </div>
          )}
          {overview.data && items.length === 0 && <p className="text-sm text-muted">{economyAvailability[overview.data.availability]}</p>}
          {viewingIndicators && selected ? (
            <div className="grid min-w-0 items-start gap-5 lg:grid-cols-[13rem_minmax(0,1fr)]">
              <nav aria-label="Select an indicator" className="grid gap-3 lg:gap-4">
                {economyGroups.map(({ title, categories }) => {
                  const group = items.filter(({ indicator }) => categories.includes(indicator.category));
                  if (!group.length) return null;
                  return (
                    <div key={title} className="grid gap-1">
                      <p className="px-2 text-xs font-semibold text-muted">{title}</p>
                      <div className="flex flex-wrap gap-1 lg:grid">
                        {group.map(({ indicator }) => (
                          <Link key={indicator.id} href={countryPath(code, indicator.id, years)} scroll={false}
                            aria-current={selected.indicator.id === indicator.id ? "page" : undefined}
                            className={workspaceLink(selected.indicator.id === indicator.id)}>
                            {economyLabel(indicator)}
                          </Link>
                        ))}
                      </div>
                    </div>
                  );
                })}
              </nav>
              <CountryIndicator code={code} item={selected} years={years} loadHistory={loadHistory} />
            </div>
          ) : items.length > 0 && (
            <CountryOverview code={code} items={items} loadHistory={(item, signal) => loadHistory(item, 1, signal)} />
          )}
        </>
      )}
    </div>
  );
}
