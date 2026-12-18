"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { Star } from "lucide-react";
import { apiBlob } from "@/lib/auth";
import {
  formatPrice,
  formatSignedMoney,
  instrumentBusinessPath,
  instrumentFinancialsPath,
  instrumentPath,
  instrumentResearchPath,
  instrumentThesisPath,
  instrumentValuationPath,
  type CompanyProfile,
} from "@/lib/instruments";
import { useApiQuery } from "@/lib/use-api-query";
import { addToWatchlist, listWatchlist, removeFromWatchlist } from "@/lib/watchlist";

export type CompanyTab = "overview" | "business" | "financials" | "valuation" | "research" | "thesis";

export function CompanyIdentity({ company, tab }: { company: CompanyProfile; tab: CompanyTab }) {
  const currency = company.currency ?? "USD";
  const quote = company.quote;
  const changePercent =
    quote?.price && quote.change != null && quote.price !== 0
      ? (quote.change / quote.price) * 100
      : quote?.changePercent;
  const up = (quote?.change ?? changePercent ?? 0) >= 0;
  const base = instrumentPath(company.symbol);

  return (
    <>
      <div className="flex flex-wrap items-center gap-x-7 gap-y-5">
        <div className="flex min-w-0 flex-[1_1_360px] items-center gap-[18px]">
          <CompanyMark symbol={company.symbol} name={company.name} />
          <div className="min-w-0">
            <div className="flex flex-wrap items-baseline gap-3">
              <h1 className="text-[28px] font-normal tracking-[-0.02em] text-foreground">{company.name}</h1>
              <span className="text-sm font-semibold tracking-[0.02em] text-secondary">{company.symbol}</span>
            </div>
            <div className="mt-1.5 flex flex-wrap items-center gap-2 text-[13.5px] text-dim">
              {[company.exchange, company.sector, company.industry].filter(Boolean).map((item, index) => (
                <span key={item} className="flex items-center gap-2">
                  {index > 0 ? <span className="text-[#3A4048]">·</span> : null}
                  {item}
                </span>
              ))}
            </div>
          </div>
        </div>

        <div className="flex flex-col items-end gap-1">
          <div className="text-[30px] font-light tracking-[-0.02em] text-foreground">{formatPrice(quote?.price, currency) ?? "—"}</div>
          {changePercent != null || quote?.change != null ? (
            <div className={`flex gap-2.5 text-[13.5px] font-medium ${up ? "text-[#56A177]" : "text-[#C1605A]"}`}>
              {changePercent != null ? <span>{`${changePercent >= 0 ? "+" : ""}${changePercent.toFixed(2)}%`}</span> : null}
              {formatSignedMoney(quote?.change, currency) ? <span>{formatSignedMoney(quote?.change, currency)}</span> : null}
              <span className="font-normal text-subtle">today</span>
            </div>
          ) : null}
        </div>

        <div className="flex items-center gap-2">
          <WatchlistToggle symbol={company.symbol} />
          <Link
            href={instrumentResearchPath(company.symbol)}
            className="flex h-[38px] items-center gap-2 rounded-[10px] bg-hairline px-3.5 text-[13.5px] font-medium text-secondary hover:bg-[#1C2027] hover:text-foreground"
          >
            Start Research
          </Link>
        </div>
      </div>

      <div className="-mt-1.5 flex flex-wrap gap-x-7 gap-y-1 border-b border-hairline">
        <TabLink href={base} active={tab === "overview"}>
          Overview
        </TabLink>
        <TabLink href={instrumentBusinessPath(company.symbol)} active={tab === "business"}>
          Business
        </TabLink>
        <TabLink href={instrumentFinancialsPath(company.symbol)} active={tab === "financials"}>
          Financials
        </TabLink>
        <TabLink href={instrumentValuationPath(company.symbol)} active={tab === "valuation"}>
          Valuation
        </TabLink>
        <TabLink href={instrumentResearchPath(company.symbol)} active={tab === "research"}>
          Research
        </TabLink>
        <TabLink href={instrumentThesisPath(company.symbol)} active={tab === "thesis"}>
          Thesis
        </TabLink>
      </div>
    </>
  );
}

function WatchlistToggle({ symbol }: { symbol: string }) {
  // An unreadable watchlist shows the button as "not watching" rather than blocking the header.
  const query = useApiQuery(`watchlist-state:${symbol}`, async (signal) => {
    const items = await listWatchlist(signal).catch(() => []);
    return items.some((item) => item.symbol === symbol);
  });
  const watching = query.loading ? null : (query.data ?? false);
  const [busy, setBusy] = useState(false);

  async function toggle() {
    if (watching === null || busy) {
      return;
    }
    setBusy(true);
    try {
      if (watching) {
        await removeFromWatchlist(symbol);
        query.setData(() => false);
      } else {
        await addToWatchlist(symbol);
        query.setData(() => true);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <button
      type="button"
      onClick={toggle}
      disabled={watching === null || busy}
      className={`flex h-[38px] items-center gap-2 rounded-[10px] border px-3.5 text-[13.5px] font-medium disabled:opacity-60 ${
        watching
          ? "border-transparent bg-[rgba(142,156,224,0.14)] text-link-hover hover:bg-[rgba(142,156,224,0.2)]"
          : "border-edge text-secondary hover:bg-[#14171B] hover:text-foreground"
      }`}
    >
      <Star size={14} strokeWidth={1.7} fill={watching ? "currentColor" : "none"} aria-hidden="true" />
      {watching ? "On Watchlist" : "Add to Watchlist"}
    </button>
  );
}

export function CompanyMark({ symbol, name, size = 52 }: { symbol: string; name: string; size?: number }) {
  const [src, setSrc] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    let objectUrl: string | null = null;
    apiBlob(`/api/instruments/${encodeURIComponent(symbol)}/logo`).then((blob) => {
      if (!active || !blob) {
        return;
      }
      objectUrl = URL.createObjectURL(blob);
      setSrc(objectUrl);
    });
    return () => {
      active = false;
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [symbol]);

  const box = { width: size, height: size, borderRadius: Math.round(size * 0.27) };

  if (src) {
    // An object URL of a blob fetched with the user's session: next/image has nothing to optimize or fetch.
    // eslint-disable-next-line @next/next/no-img-element
    return <img src={src} alt="" style={{ ...box, padding: Math.round(size * 0.115) }} className="shrink-0 bg-[#191C21] object-contain" />;
  }

  return (
    <div
      style={{ ...box, fontSize: Math.round(size * 0.4) }}
      className="flex shrink-0 items-center justify-center bg-[#191C21] font-semibold text-secondary"
    >
      {name[0]?.toUpperCase()}
    </div>
  );
}

function TabLink({ href, active, children }: { href: string; active: boolean; children: ReactNode }) {
  if (active) {
    return <span className="-mb-px border-b-2 border-link py-3 text-sm font-semibold text-foreground">{children}</span>;
  }
  return (
    <Link href={href} className="py-3 text-sm font-medium text-dim hover:text-foreground">
      {children}
    </Link>
  );
}
