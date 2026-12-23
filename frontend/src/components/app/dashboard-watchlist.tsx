"use client";

import { Ellipsis, Plus } from "lucide-react";
import Link from "next/link";
import { useEffect, useId, useState } from "react";
import { Area, AreaChart, YAxis } from "recharts";
import { ChartContainer } from "@/components/ui/chart";
import { apiBlob } from "@/lib/auth";
import { formatShortDate } from "@/lib/format";
import {
  dailyChangePercent,
  formatPrice,
  getInstrument,
  getInstrumentPrices,
  instrumentPath,
  instrumentResearchPath,
  type PricePoint,
} from "@/lib/instruments";
import { useApiQuery } from "@/lib/use-api-query";
import { listWatchlist, removeFromWatchlist } from "@/lib/watchlist";
import styles from "./dashboard-watchlist.module.css";

/*
 * Avatar and Chip adapted from BoardUI. Area Chart adapted from shadcn/ui.
 * MIT License
 * Copyright (c) 2026 Mertcan Dundar Esmergul (BoardUI)
 * Copyright (c) 2023 shadcn
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
const examples = [
  { symbol: "AAPL", name: "Apple" },
  { symbol: "NVDA", name: "NVIDIA" },
  { symbol: "MSFT", name: "Microsoft" },
  { symbol: "AMZN", name: "Amazon" },
];
const sessionCount = 7;
const focus = "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-outline-accent";
const transition = "transition-colors duration-150 motion-reduce:transition-none";
const addAction = `inline-flex min-h-9 items-center justify-center gap-1.5 rounded-lg bg-primary px-3 text-xs font-semibold text-on-primary! hover:bg-primary-hover ${focus} ${transition}`;
const textAction = `inline-flex min-h-8 items-center gap-1.5 rounded-sm text-xs font-semibold text-chart-accent! hover:underline underline-offset-4 ${focus}`;
const menuItem = `block w-full rounded-md px-2.5 py-2 text-left text-xs hover:bg-hairline ${focus} ${transition}`;

async function loadWatchlist(signal: AbortSignal) {
  const saved = await listWatchlist(signal);
  return Promise.all(saved.slice(0, 4).map(async ({ symbol }) => {
    const [company, history] = await Promise.all([
      getInstrument(symbol, signal).catch(() => null),
      getInstrumentPrices(symbol, signal).catch(() => []),
    ]);
    const validSessions = new Map<string, PricePoint>();
    for (const point of history) {
      if (Number.isFinite(point.close) && point.close > 0 && Number.isFinite(Date.parse(point.date))) {
        validSessions.set(point.date, point);
      }
    }
    const sessions = [...validSessions.values()].sort((a, b) => a.date.localeCompare(b.date)).slice(-sessionCount);
    return { symbol, name: company?.name || symbol, currency: company?.currency, quote: company?.quote, sessions };
  }));
}

type WatchlistCompany = Awaited<ReturnType<typeof loadWatchlist>>[number];

export function DashboardWatchlist({ userId }: { userId: number }) {
  const headingId = useId();
  const { data: rows, loading, error, reload, setData } = useApiQuery(
    `dashboard-watchlist:${userId}`,
    loadWatchlist,
    "Could not load your watchlist.",
  );
  const [removing, setRemoving] = useState(false);
  const [removeError, setRemoveError] = useState(false);
  const hasRows = Boolean(rows?.length);

  async function remove(symbol: string) {
    if (removing) return;
    setRemoving(true);
    setRemoveError(false);
    try {
      await removeFromWatchlist(symbol);
      setData((current) => current?.filter((item) => item.symbol !== symbol));
      reload();
    } catch {
      setRemoveError(true);
    } finally {
      setRemoving(false);
    }
  }

  return (
    <section aria-labelledby={headingId} className="min-h-56 rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7 lg:col-span-full">
      <div className="flex items-center justify-between gap-3">
        <h2 id={headingId} className="text-[17px] font-medium text-foreground">Watchlist</h2>
        {(hasRows || error) && (
          <Link href="/research" className={addAction}>
            <Plus aria-hidden="true" className="size-3.5" /> Add company
          </Link>
        )}
      </div>
      {(error || removeError) && (
        <div className="mt-3 flex flex-wrap items-center gap-x-3">
          <p role="status" className="text-sm text-muted">
            {error ? "Could not load your watchlist." : "Could not remove the company. Try again from its actions menu."}
          </p>
          {error && <button type="button" className={textAction} onClick={reload}>Try again</button>}
        </div>
      )}
      <div className="mt-3" aria-busy={loading}>
        {loading ? (
          <div>
            <p role="status" className="sr-only">Loading watchlist…</p>
            <div aria-hidden="true" className="space-y-2 motion-safe:animate-pulse">
              {Array.from({ length: 3 }, (_, index) => (
                <div key={index} className="h-9 rounded-lg bg-app-background" />
              ))}
            </div>
          </div>
        ) : rows?.length ? (
          <>
            <table className="w-full table-fixed text-left">
              <caption className="sr-only">First four companies in your watchlist</caption>
              <thead className="text-[11px] font-semibold text-muted">
                <tr>
                  <th scope="col" className="w-[40%] pb-2 sm:w-[44%]">Company</th>
                  <th scope="col" className="w-[28%] pb-2">Latest quote</th>
                  <th scope="col" className="pb-2">Last 7 <span className="hidden sm:inline">trading </span>sessions</th>
                  <th scope="col" className="w-8"><span className="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                {rows.map((company) => (
                  <WatchlistRow key={company.symbol} company={company} removing={removing} onRemove={remove} />
                ))}
              </tbody>
            </table>
            <div className="mt-2 flex justify-end">
              <Link href="/watchlist" className={textAction}>
                View watchlist
              </Link>
            </div>
          </>
        ) : !error ? (
          <div className="flex flex-col items-center gap-2 py-4 text-center">
            <div className="mb-1 flex justify-center" aria-hidden="true">
              {examples.map(({ symbol, name }, index) => (
                <CompanyAvatar key={symbol} symbol={symbol} name={name} groupIndex={index} />
              ))}
            </div>
            <h3 className="text-lg font-semibold text-foreground">Build your watchlist</h3>
            <p className="text-sm text-muted">Follow the companies you&apos;re interested in and keep your research organized.</p>
            <Link href="/research" className={`${addAction} mt-2`}>
              <Plus aria-hidden="true" className="size-4" /> Add your first company
            </Link>
          </div>
        ) : null}
      </div>
    </section>
  );
}

function WatchlistRow({ company, removing, onRemove }: {
  company: WatchlistCompany;
  removing: boolean;
  onRemove: (symbol: string) => Promise<void>;
}) {
  const menuId = useId();
  const { symbol, name, currency, quote, sessions } = company;
  const price = quote?.price != null && Number.isFinite(quote.price) ? quote.price : null;
  const priceText = currency ? formatPrice(price, currency) : price?.toLocaleString("en-US", { maximumFractionDigits: 4 });
  const quoteDate = formatShortDate(quote?.asOf);

  return (
    <tr>
      <td className="py-2 pr-2">
        <Link href={instrumentPath(symbol)} className={`flex min-w-0 items-center gap-2 rounded-md sm:gap-3 ${focus}`}>
          <CompanyAvatar symbol={symbol} name={name} />
          <span className="min-w-0">
            <span className="block text-xs leading-tight font-semibold text-foreground [overflow-wrap:anywhere] sm:truncate sm:text-sm" title={name}>{name}</span>
            <span className="block truncate text-[11px] text-muted">{symbol}</span>
          </span>
        </Link>
      </td>
      <td className="py-2 pr-2">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="text-xs font-semibold tabular-nums text-foreground" title={quoteDate ?? undefined}>
            {priceText ?? <Unavailable label="Price unavailable" />}
          </span>
          {price !== null && currency && <span className="text-[10px] text-muted">{currency}</span>}
          <DailyChange value={dailyChangePercent(quote?.price, quote?.change, quote?.changePercent)} />
        </div>
      </td>
      <td className="py-2 pr-2">
        <RecentSessions sessions={sessions} />
      </td>
      <td className="py-2 text-right">
        <button type="button" popoverTarget={menuId} aria-label={`Actions for ${symbol}`}
          className={`inline-grid size-8 place-items-center rounded-lg text-muted hover:bg-hairline hover:text-foreground ${focus} ${transition}`}>
          <Ellipsis aria-hidden="true" className="size-4" />
        </button>
        <div id={menuId} popover="auto" aria-label={`Actions for ${symbol}`}
          className={`${styles.menu} min-w-40 rounded-xl border-0 bg-card-alt p-1.5 text-left text-secondary`}>
          <Link href={instrumentPath(symbol)} className={menuItem}>View company</Link>
          <Link href={instrumentResearchPath(symbol)} className={menuItem}>Open research</Link>
          <button type="button" popoverTarget={menuId} popoverTargetAction="hide" disabled={removing}
            className={`${menuItem} text-negative disabled:opacity-50`}
            onClick={() => void onRemove(symbol)}>
            Remove from watchlist
          </button>
        </div>
      </td>
    </tr>
  );
}

function Unavailable({ label }: { label: string }) {
  return <span className="text-muted"><span className="sr-only">{label}</span><span aria-hidden="true">—</span></span>;
}

function DailyChange({ value }: { value?: number | null }) {
  if (value == null || !Number.isFinite(value)) return null;
  const color = value > 0 ? "text-positive" : value < 0 ? "text-negative" : "text-muted";
  const text = `${value > 0 ? "+" : ""}${value.toFixed(2)}%`;
  return (
    <span className={`inline-flex rounded-md bg-[color-mix(in_srgb,currentColor_10%,transparent)] px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap tabular-nums ${color}`}>
      <span className="sr-only">Daily change </span>{text}
    </span>
  );
}

function CompanyAvatar({ symbol, name, groupIndex }: { symbol: string; name: string; groupIndex?: number }) {
  const [source, setSource] = useState<string | null>(null);
  useEffect(() => {
    let cancelled = false;
    let url: string | undefined;
    void apiBlob(`/api/instruments/${encodeURIComponent(symbol)}/logo`).then((blob) => {
      if (!cancelled && blob) {
        url = URL.createObjectURL(blob);
        setSource(url);
      }
    }).catch(() => {});
    return () => {
      cancelled = true;
      if (url) URL.revokeObjectURL(url);
    };
  }, [symbol]);

  return (
    <span aria-hidden="true" className={`inline-grid shrink-0 place-items-center overflow-hidden rounded-full bg-surface-strong font-semibold text-secondary ${symbol === "AAPL" ? styles.appleAvatar : ""} ${groupIndex == null ? "size-7 text-[10px] sm:size-8" : `size-14 text-lg ${styles.avatar}`}`}
      style={groupIndex == null ? undefined : { animationDelay: `${groupIndex * 50}ms` }}>
      {source ? (
        // The authenticated logo endpoint returns a blob URL.
        // eslint-disable-next-line @next/next/no-img-element
        <img src={source} alt="" decoding="async" className="size-full object-contain p-[18%]" />
      ) : name.slice(0, 1).toUpperCase()}
    </span>
  );
}

const sparklineConfig = { close: { label: "Close", color: "var(--sapio-chart-accent)" } };

function RecentSessions({ sessions }: { sessions: PricePoint[] }) {
  if (sessions.length !== sessionCount) return <Unavailable label="Seven-session history unavailable" />;
  const first = sessions[0];
  const last = sessions[sessionCount - 1];
  const performance = (last.close / first.close - 1) * 100;
  const summary = `Seven trading sessions, ${performance > 0 ? "+" : ""}${performance.toFixed(2)}%`;
  return (
    <ChartContainer
      role="img" aria-label={summary} title={summary}
      config={sparklineConfig} initialDimension={{ width: 75, height: 28 }}
      className="h-7 w-full min-w-0 max-w-32 aspect-auto"
    >
      <AreaChart data={sessions} accessibilityLayer={false} margin={{ top: 2, right: 2, bottom: 1, left: 2 }}>
        <YAxis hide domain={["dataMin", "dataMax"]} />
        <Area dataKey="close" type="linear" stroke="var(--color-close)" strokeWidth={1.4}
          fill="var(--color-close)" fillOpacity={0.14} isAnimationActive={false} />
      </AreaChart>
    </ChartContainer>
  );
}
