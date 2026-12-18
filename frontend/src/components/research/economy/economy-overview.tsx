"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { canShowEconomyValue, countryPath, type EconomyHistory, type EconomyItem } from "@/lib/economy";
import { useApiQuery } from "@/lib/use-api-query";
import { countryGeography, economicSensitivities, economyGroups, economyLabel, indicatorCopy, overviewIndicators, usEconomyProfile } from "./economy-content";
import { EconomySourceDetails, IndicatorCard, LatestReading } from "./economy-indicator";
import { chartPeriods, formatEconomyPeriod, formatEconomyValue, showObservation } from "./economy-series";

function contextLine(item: EconomyItem, history?: EconomyHistory) {
  const { indicator, latest } = item;
  if (indicator.availability !== "AVAILABLE" || !showObservation(latest) || latest.availability !== "AVAILABLE") return null;
  const period = formatEconomyPeriod(latest.periodStart, latest.frequency);
  const title = economyLabel(indicator);
  const reading = `${title} was ${formatEconomyValue(latest.value, latest.unit)} in ${period}`;
  if (history?.availability !== "AVAILABLE") return `${reading}.`;
  const periods = chartPeriods(history, indicator.frequency);
  const previous = periods[periods.findIndex((entry) => entry.period === latest.periodStart) - 1];
  if (previous?.value == null || [latest.status, previous.status].some((status) => status === "B" || status === "D")) return `${reading}.`;
  return `${reading}, compared with ${formatEconomyValue(previous.value, latest.unit)} in ${formatEconomyPeriod(previous.period, latest.frequency)}.`;
}

export function CountryOverview({ code, items, loadHistory }: {
  code: string;
  items: EconomyItem[];
  loadHistory: (item: EconomyItem, signal: AbortSignal) => Promise<EconomyHistory>;
}) {
  const featured = overviewIndicators.flatMap((id) => items.find(({ indicator }) => indicator.id === id) ?? []);
  const authorized = featured.filter(({ indicator }) => canShowEconomyValue(indicator.availability));
  const historyKey = authorized.map(({ indicator }) => `${indicator.id}:${indicator.lastSuccessfulSync}`).join("|");
  const history = useApiQuery(historyKey ? `${code}:${historyKey}` : null, async (signal) => {
    const results = await Promise.allSettled(authorized.map((item) => loadHistory(item, signal)));
    return Object.fromEntries(authorized.map(({ indicator }, index) => [indicator.id, results[index]]));
  });

  function historyFor(item: EconomyItem) {
    const result = history.data?.[item.indicator.id];
    const data = result?.status === "fulfilled" ? result.value : undefined;
    const restricted = data?.availability === "NOT_LICENSED" || data?.availability === "UNSUPPORTED";
    const visible: EconomyItem = restricted
      ? { indicator: { ...item.indicator, availability: data.availability }, latest: null } : item;
    return {
      visible, data, reload: history.reload,
      loading: canShowEconomyValue(item.indicator.availability) && history.loading,
      error: result?.status === "rejected" || history.error ? "History could not be loaded." : null,
    };
  }

  const context = featured.flatMap((item) => {
    const { visible, data } = historyFor(item);
    const line = contextLine(visible, data);
    return line ? [line] : [];
  }).slice(0, 2);
  const geography = countryGeography[code];
  const profile = code === "USA" ? usEconomyProfile : null;

  return (
    <div className="grid gap-8">
      <section className="grid gap-3" aria-labelledby="economic-overview">
        <h2 id="economic-overview" className="text-lg font-semibold">Economic overview</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {featured.map((item) => {
            const { visible, ...state } = historyFor(item);
            return <IndicatorCard key={item.indicator.id} code={code} item={visible} history={state} />;
          })}
        </div>
      </section>
      {context.length > 0 && (
        <section className="grid gap-2" aria-labelledby="economic-context">
          <h2 id="economic-context" className="text-lg font-semibold">Economic context</h2>
          <p className="max-w-3xl text-sm leading-relaxed text-muted">{context.join(" ")}</p>
        </section>
      )}
      <div className="grid items-start gap-5 lg:grid-cols-2">
        {economyGroups.map(({ title, categories }) => {
          const groupItems = items.filter(({ indicator }) => categories.includes(indicator.category));
          if (!groupItems.length) return null;
          return (
            <section key={title} aria-label={title} className="grid gap-4 rounded-2xl bg-card p-4 sm:p-5">
              <h2 className="text-base font-semibold">{title}</h2>
              {groupItems.map((item) => {
                const { indicator, latest } = historyFor(item).visible;
                const copy = indicatorCopy[indicator.id];
                return (
                  <div key={indicator.id} className="grid gap-1.5">
                    <Link href={countryPath(code, indicator.id)} className="inline-flex w-fit items-center gap-1.5 rounded-sm text-sm font-semibold text-link hover:text-link-hover">
                      {economyLabel(indicator)} <ArrowRight size={13} aria-hidden="true" />
                    </Link>
                    {!overviewIndicators.includes(indicator.id) && <LatestReading indicator={indicator} point={latest} compact />}
                    <p className="text-sm leading-relaxed text-muted">{copy?.meaning ?? indicator.description} {(indicator.id === "government_bond_yield_10y" || categories.includes("PUBLIC_FINANCES")) && copy?.interpretation}</p>
                    {!overviewIndicators.includes(indicator.id) && <EconomySourceDetails indicator={indicator} point={latest} />}
                  </div>
                );
              })}
            </section>
          );
        })}
      </div>
      <section aria-labelledby="economic-sensitivities" className="grid gap-3">
        <h2 id="economic-sensitivities" className="text-lg font-semibold">Economic sensitivities</h2>
        <dl className="grid gap-4 md:grid-cols-3">
          {economicSensitivities.map(({ name, explanation }) => (
            <div key={name} className="grid content-start gap-1">
              <dt className="text-sm font-semibold">{name}</dt>
              <dd className="text-sm leading-relaxed text-muted">{explanation}</dd>
            </div>
          ))}
        </dl>
        <Link href="/research/industries#industry-sectors" className="inline-flex w-fit items-center gap-1.5 rounded-sm text-sm font-semibold text-link hover:text-link-hover">
          Explore industry sectors <ArrowRight size={14} aria-hidden="true" />
        </Link>
      </section>
      {profile && (
        <section aria-labelledby="country-profile" className="grid gap-3 rounded-2xl bg-card p-4 sm:p-5">
          <h2 id="country-profile" className="text-base font-semibold">Country profile</h2>
          <dl className="grid gap-3 text-sm sm:grid-cols-3">
            <div><dt className="text-xs text-muted">Currency</dt><dd><a href={profile.currencySource} className="text-link hover:text-link-hover">{profile.currency}</a></dd></div>
            <div><dt className="text-xs text-muted">Region</dt><dd>{geography?.region}</dd></div>
            <div><dt className="text-xs text-muted">Central bank</dt><dd><a href={profile.centralBankSource} className="text-link hover:text-link-hover">{profile.centralBank}</a></dd></div>
          </dl>
          <p className="text-sm leading-relaxed text-muted">{profile.structure} <a href={profile.structureSource} className="text-link hover:text-link-hover">BEA industry accounts</a></p>
        </section>
      )}
    </div>
  );
}
