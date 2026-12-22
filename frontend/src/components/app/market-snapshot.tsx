"use client";

import { ChartNoAxesCombined } from "lucide-react";
import Link from "next/link";
import { useRef, useState, useSyncExternalStore } from "react";
import { Area, AreaChart, YAxis } from "recharts";
import { CompanyMark } from "@/components/company/company-identity";
import { ChartContainer } from "@/components/ui/chart";
import { api } from "@/lib/auth";
import { useApiQuery } from "@/lib/use-api-query";

const categories = [
  { id: "MOST_ACTIVE", label: "Most active" },
  { id: "GAINERS", label: "Top gainers" },
  { id: "LOSERS", label: "Top losers" },
] as const;
type Category = typeof categories[number]["id"];

type Mover = {
  symbol: string;
  name: string;
  price: number | null;
  changePercent: number | null;
  quoteAt: string | null;
  dailyCloses: { date: string; close: number }[];
};

type Snapshot = {
  available: boolean;
  retrievedAt: string | null;
  companies: Mover[];
};

const cacheTtl = 3 * 60 * 1000;
const colors = { positive: "var(--sapio-positive)", negative: "var(--sapio-negative)", neutral: "var(--sapio-muted)" };
const usd = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD", maximumFractionDigits: 4 });
const percentage = new Intl.NumberFormat("en-US", {
  style: "percent", minimumFractionDigits: 2, maximumFractionDigits: 2, signDisplay: "exceptZero",
});
const easternTime = new Intl.DateTimeFormat("en-US", {
  timeZone: "America/New_York", month: "short", day: "numeric",
  hour: "numeric", minute: "2-digit", timeZoneName: "short",
});

const subscribeToPreview = () => () => {};

function isLocalMockPreview() {
  if (process.env.NODE_ENV !== "development") return false;
  const { hostname, search } = window.location;
  return ["localhost", "127.0.0.1", "[::1]"].includes(hostname)
    && new URLSearchParams(search).get("marketPreview") === "mock";
}

function mockSnapshot(category: Category): Snapshot {
  const fixtures = [
    { name: "Example North", price: 42.18, changePercent: 1.24, closes: [39.78, 40.2, 39.9, 41.1, 40.82, 42.2, 42.18] },
    { name: "Example South", price: 18.42, changePercent: -2.13, closes: [20.1, 19.7, 19.8, 19.4, 19.6, 18.82, 18.42] },
    { name: "Example East", price: 67.55, changePercent: 3.18, closes: [65.3, 64.8, 65.8, 66.2, 65.4, 66.1, 67.55] },
    { name: "Example West", price: 31.03, changePercent: -0.82, closes: [] },
  ];
  const dates = ["2025-01-21", "2025-01-22", "2025-01-23", "2025-01-24", "2025-01-27", "2025-01-28", "2025-01-29"];
  const companies = fixtures.map(({ name, price, changePercent, closes }, index) => ({
    name, price, changePercent, symbol: `DEMO${index + 1}`, quoteAt: null,
    dailyCloses: closes.map((close, i) => ({ date: dates[i], close })),
  }));
  const ranked = category === "MOST_ACTIVE" ? companies : companies
    .filter(({ changePercent }) => category === "GAINERS" ? changePercent > 0 : changePercent < 0)
    .sort((a, b) => category === "GAINERS" ? b.changePercent - a.changePercent : a.changePercent - b.changePercent);
  return { available: true, companies: ranked, retrievedAt: null };
}

export function MarketSnapshot() {
  const mock = useSyncExternalStore<boolean | null>(subscribeToPreview, isLocalMockPreview, () => null);
  const [category, setCategory] = useState<Category>("MOST_ACTIVE");
  const cache = useRef(new Map<Category, { data: Snapshot; expiresAt: number }>());
  const { data: liveData, loading, error, reload } = useApiQuery(
    mock === false ? category : null,
    async (signal) => {
      const cached = cache.current.get(category);
      if (cached && cached.expiresAt > Date.now()) return cached.data;
      const snapshot = await api<Snapshot>(`/api/market/snapshot?category=${category}`, { signal });
      if (!signal.aborted) {
        const expiresAt = snapshot.retrievedAt ? Date.parse(snapshot.retrievedAt) + cacheTtl : Date.now() + cacheTtl;
        cache.current.set(category, { data: snapshot, expiresAt });
      }
      return snapshot;
    },
    "Market data is temporarily unavailable.",
  );

  const pending = mock === null || loading;
  const data = mock ? mockSnapshot(category) : liveData;
  const latestQuote = data?.companies.reduce<string | null>((latest, { quoteAt }) =>
    quoteAt && (!latest || Date.parse(quoteAt) > Date.parse(latest)) ? quoteAt : latest, null);
  const showTrends = data?.companies.some(({ dailyCloses }) => dailyCloses?.length >= 2) ?? false;
  const columns = showTrends
    ? "grid-cols-[minmax(0,1fr)_4.5rem_3rem] sm:grid-cols-[minmax(0,1fr)_5rem_3.5rem]"
    : "grid-cols-[minmax(0,1fr)_auto]";

  return (
    <section aria-labelledby="market-heading" className="min-h-56 rounded-2xl border border-hairline bg-card px-5 py-5 font-sans sm:px-7">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <h2 id="market-heading" className="text-[17px] font-medium text-foreground">Market snapshot</h2>
        <p className="text-xs text-muted">{mock ? "Mock data · Local preview" : "U.S. listings · FMP"}</p>
      </div>

      {(pending || !data || data.available) && (
        <div role="group" aria-label="Market movers" className="mt-3 grid grid-cols-3 gap-1 rounded-xl bg-app-background p-1">
          {categories.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              aria-pressed={category === id}
              onClick={() => setCategory(id)}
              className={`min-h-8 rounded-lg px-1 text-[11px] leading-tight font-semibold transition-colors duration-150 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-outline-accent motion-reduce:transition-none sm:text-xs ${category === id ? "bg-primary text-on-primary" : "text-muted hover:bg-hairline hover:text-foreground"}`}
            >
              {label}
            </button>
          ))}
        </div>
      )}

      <div className="mt-3" aria-busy={pending}>
        {pending ? (
          <div>
            <p role="status" className="sr-only">Loading market data…</p>
            <div aria-hidden="true" className="space-y-2 motion-safe:animate-pulse">
              {Array.from({ length: 3 }, (_, index) => (
                <div key={index} className="flex h-9 items-center gap-2.5">
                  <div className="size-7 shrink-0 rounded-lg bg-edge" />
                  <div className="h-2.5 w-28 max-w-[40%] rounded-full bg-edge" />
                  <div className="ml-auto h-2.5 w-12 rounded-full bg-edge" />
                </div>
              ))}
            </div>
          </div>
        ) : error || !data ? (
          <div className="py-2 text-sm text-muted">
            <p role="status">Market data is temporarily unavailable.</p>
            <button type="button" onClick={reload}
              className="mt-1 min-h-7 rounded-sm text-xs font-semibold text-chart-accent underline-offset-4 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-outline-accent">
              Try again
            </button>
          </div>
        ) : !data.available ? (
          <div className="flex min-h-[112px] items-center gap-3">
            <span aria-hidden="true" className="grid size-10 shrink-0 place-items-center rounded-lg bg-app-background text-chart-accent">
              <ChartNoAxesCombined className="size-4" strokeWidth={1.6} />
            </span>
            <p role="status" className="text-sm text-muted">Market data display is unavailable.</p>
          </div>
        ) : data.companies.length === 0 ? (
          <p role="status" className="py-3 text-sm text-muted">No companies reported for this category.</p>
        ) : (
          <>
            <div className={`grid ${columns} gap-2 px-1 text-[10px] font-semibold text-muted`} aria-hidden="true">
              <span>Company</span>
              <span className="text-right">Quote / day</span>
              {showTrends && <span className="text-right">Sessions</span>}
            </div>
            <ol aria-label={mock ? "Mock market movers" : "Companies ranked by FMP"} className="mt-1">
              {data.companies.map((company) => (
                <MarketRow key={company.symbol} company={company} mock={mock === true} columns={columns} showTrends={showTrends} />
              ))}
            </ol>
          </>
        )}
      </div>

      {data?.available && data.retrievedAt && (
        <p className="mt-2 text-[10px] leading-relaxed text-muted">
          {latestQuote ? "Latest quote " : "Retrieved "}
          <time dateTime={latestQuote ?? data.retrievedAt}>{easternTime.format(new Date(latestQuote ?? data.retrievedAt))}</time>
          {" · Quotes may be delayed"}
        </p>
      )}
    </section>
  );
}

function MarketRow({ company, mock, columns, showTrends }: { company: Mover; mock: boolean; columns: string; showTrends: boolean }) {
  const { symbol, name, price, changePercent, quoteAt, dailyCloses = [] } = company;
  const firstClose = dailyCloses[0];
  const lastClose = dailyCloses.at(-1);
  const rowClassName = `grid min-h-11 ${columns} items-center gap-2 rounded-lg px-1 py-1`;
  const color = colors[changePercent == null || changePercent === 0 ? "neutral" : changePercent > 0 ? "positive" : "negative"];

  const content = (
    <>
      <div className="flex min-w-0 items-center gap-2.5">
        <span aria-hidden="true" className="shrink-0">
          {mock
            ? <span className="grid size-7 place-items-center rounded-lg bg-app-background text-xs text-muted">{symbol.at(-1)}</span>
            : <CompanyMark symbol={symbol} name={name} size={28} />}
        </span>
        <div className="min-w-0">
          <p title={name} className="text-xs leading-tight font-semibold text-foreground [overflow-wrap:anywhere] sm:truncate">{name}</p>
          <p className="text-[11px] leading-tight text-muted">{symbol}</p>
        </div>
      </div>
      <div className="text-right tabular-nums" title={quoteAt ? easternTime.format(new Date(quoteAt)) : undefined}>
        <p className="text-xs leading-tight font-semibold text-foreground">
          <span className="sr-only">Price: </span>{price == null ? "Unavailable" : usd.format(price)}
        </p>
        {changePercent == null ? (
          <p className="text-[10px] text-muted"><span className="sr-only">Daily change unavailable</span><span aria-hidden="true">—</span></p>
        ) : (
          <span className="inline-flex rounded-md bg-[color-mix(in_srgb,currentColor_10%,transparent)] px-1.5 py-0.5 text-[10px] leading-tight font-semibold whitespace-nowrap" style={{ color }}>
            <span className="sr-only">Daily change: </span>{percentage.format(changePercent / 100)}
          </span>
        )}
      </div>
      {showTrends && (dailyCloses.length >= 2 && firstClose && lastClose ? (
        <ChartContainer
          config={{ close: { label: "Daily close", color: "var(--sapio-chart-accent)" } }}
          className="h-7 w-full"
          initialDimension={{ width: 48, height: 28 }}
          role="img"
          aria-label={`Closing prices for ${dailyCloses.length} trading sessions ending ${lastClose.date}`}
          title={`${dailyCloses.length} trading-session closes · ${firstClose.date} to ${lastClose.date}`}
        >
          <AreaChart data={dailyCloses} margin={{ top: 2, bottom: 1, left: 1, right: 1 }} accessibilityLayer={false}>
            <YAxis hide domain={["dataMin", "dataMax"]} />
            <Area
              dataKey="close"
              type="linear"
              stroke="var(--color-close)"
              fill="var(--color-close)"
              fillOpacity={0.15}
              strokeWidth={1.2}
              dot={false}
              activeDot={false}
              isAnimationActive={false}
              baseValue="dataMin"
            />
          </AreaChart>
        </ChartContainer>
      ) : (
        <span className="text-right text-[10px] text-muted"><span className="sr-only">Daily price history unavailable</span><span aria-hidden="true">—</span></span>
      ))}
    </>
  );

  return (
    <li>
      {mock ? <div className={rowClassName}>{content}</div> : (
        <Link
          href={`/company/${encodeURIComponent(symbol)}`}
          prefetch={false}
          className={`${rowClassName} transition-colors duration-150 hover:bg-hairline focus-visible:outline-2 focus-visible:outline-outline-accent motion-reduce:transition-none`}
        >
          {content}
        </Link>
      )}
    </li>
  );
}
