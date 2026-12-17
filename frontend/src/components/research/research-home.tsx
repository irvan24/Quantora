"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import {
  ArrowRight, Building2, ChevronLeft, ChevronRight, CircuitBoard, Factory,
  HeartPulse, Landmark, Search, ShoppingBag, ShoppingBasket, SlidersHorizontal,
  Star, Layers3, RadioTower, Zap, Fuel,
} from "lucide-react";
import { ErrorState } from "@/components/ui/error-state";
import { StatusDot } from "@/components/ui/status-dot";
import {
  discoverCompanies, instrumentPath, instrumentFinancialsPath, instrumentResearchPath,
  instrumentValuationPath, lookupCatalogCompanies, searchCompanyCatalog, type CatalogListing,
} from "@/lib/instruments";
import { listResearchVisits, type CompanyVisit } from "@/lib/research";
import { listTheses, THESIS_LOOKUP_SIZE } from "@/lib/theses";
import { useApiQuery } from "@/lib/use-api-query";
import { addToWatchlist, listWatchlist, removeFromWatchlist } from "@/lib/watchlist";
import { ResearchSkeleton } from "./research-skeleton";

const sectors = [
  { label: "Technology", icon: CircuitBoard },
  { label: "Financials", icon: Landmark },
  { label: "Healthcare", icon: HeartPulse },
  { label: "Energy", icon: Fuel },
  { label: "Industrials", icon: Factory },
  { label: "Consumer discretionary", icon: ShoppingBag },
  { label: "Consumer staples", icon: ShoppingBasket },
  { label: "Real estate", icon: Building2 },
  { label: "Utilities", icon: Zap },
  { label: "Materials", icon: Layers3 },
  { label: "Communication services", icon: RadioTower },
];

type Company = Pick<CatalogListing, "symbol" | "name" | "exchange">;

async function loadRecent(signal: AbortSignal) {
  const visits = await listResearchVisits(signal);
  const recent = [...visits].sort((a, b) => Date.parse(b.lastViewedAt) - Date.parse(a.lastViewedAt)).slice(0, 4);
  const listings = recent.length
    ? await lookupCatalogCompanies(recent.map(({ symbol }) => symbol), signal).catch(() => [])
    : [];
  const bySymbol = new Map(listings.filter(({ canOpen }) => canOpen).map((listing) => [listing.symbol, listing]));
  return recent.map((visit) => ({
    visit,
    company: bySymbol.get(visit.symbol) ?? { symbol: visit.symbol, name: visit.symbol, exchange: null },
  }));
}

const iconAction = "inline-flex size-9 shrink-0 items-center justify-center rounded-lg text-muted hover:bg-surface-raised hover:text-link disabled:opacity-50 motion-safe:transition-colors";
const textAction = "inline-flex items-center gap-1.5 rounded-md text-sm font-semibold text-link hover:text-link-hover";
const card = "rounded-2xl bg-card";
const pageSize = 6;
const thesisLabels = { ACTIVE: "Active thesis", DRAFT: "Thesis draft", NEEDS_REVIEW: "Thesis needs review", ARCHIVED: "Thesis archived" };

const dateFormat = new Intl.DateTimeFormat("en-US", { dateStyle: "medium" });

export function ResearchHome() {
  const router = useRouter();
  const recent = useApiQuery("research-recent", loadRecent);
  const theses = useApiQuery("research-theses", (signal) => listTheses(0, THESIS_LOOKUP_SIZE, signal));
  const watchlist = useApiQuery("research-watchlist", listWatchlist);
  const [pending, setPending] = useState<ReadonlySet<string>>(new Set());
  const pendingRef = useRef(new Set<string>());
  const [watchError, setWatchError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [debounced, setDebounced] = useState("");
  const [exchange, setExchange] = useState("");
  const [page, setPage] = useState(0);
  const searchInput = useRef<HTMLInputElement>(null);
  const searchResults = useRef<HTMLUListElement>(null);

  const term = query.trim();
  const waiting = term !== debounced;
  const search = useApiQuery(!waiting && term ? term : null, (signal) => searchCompanyCatalog(term, signal));
  const searching = Boolean(term) && (waiting || search.loading);
  const matches = search.data ?? [];
  const directory = useApiQuery(waiting ? null : JSON.stringify([term, exchange, page]),
    (signal) => discoverCompanies(term, exchange, page, pageSize, signal));
  const pageCount = Math.max(1, Math.ceil((directory.data?.totalItems ?? 0) / pageSize));
  const currentPage = page;

  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(query.trim()), 280);
    return () => window.clearTimeout(timer);
  }, [query]);

  async function toggleWatch(symbol: string) {
    if (!watchlist.data || pendingRef.current.has(symbol)) return;
    pendingRef.current.add(symbol);
    setPending(new Set(pendingRef.current));
    setWatchError(null);
    try {
      if (watchlist.data.some((item) => item.symbol === symbol)) {
        await removeFromWatchlist(symbol);
        watchlist.setData((items) => items?.filter((item) => item.symbol !== symbol));
      } else {
        const saved = await addToWatchlist(symbol);
        watchlist.setData((items) => items && [...items, saved]);
      }
    } catch {
      setWatchError(`Could not update the watchlist for ${symbol}. Try again.`);
    } finally {
      pendingRef.current.delete(symbol);
      setPending(new Set(pendingRef.current));
    }
  }

  function watchButton(symbol: string) {
    const saved = watchlist.data?.some((item) => item.symbol === symbol) ?? false;
    const label = saved ? `Remove ${symbol} from watchlist` : `Add ${symbol} to watchlist`;
    return (
      <button type="button" className={iconAction} aria-label={label} aria-pressed={saved} title={label}
        disabled={!watchlist.data || pending.has(symbol)} onClick={() => void toggleWatch(symbol)}>
        <Star size={17} aria-hidden="true" className={saved ? "fill-current text-link" : undefined} />
      </button>
    );
  }

  function moveResult(index: number) {
    const links = searchResults.current?.querySelectorAll<HTMLAnchorElement>("a");
    if (links?.length) links[(index + links.length) % links.length]?.focus();
  }

  return (
    <div className="mx-auto flex w-full max-w-[1320px] flex-col gap-9 px-4 py-8 sm:px-8 sm:py-10 lg:gap-10">
      <section aria-labelledby="research-title" className="flex flex-col items-center gap-2 text-center">
        <h1 id="research-title" className="text-3xl font-semibold tracking-tight sm:text-[38px]">Discover your next research.</h1>
        <p className="text-sm text-muted sm:text-base">Explore companies, industries and business models.</p>
        <form role="search" aria-label="Company discovery" className="mt-4 flex w-full max-w-[640px] items-center gap-3 rounded-2xl bg-surface-raised px-4 focus-within:ring-2 focus-within:ring-link"
          onSubmit={(event) => {
            event.preventDefault();
            if (matches[0]?.canOpen) router.push(instrumentPath(matches[0].symbol));
          }}>
          <Search size={19} className="shrink-0 text-muted" aria-hidden="true" />
          <input ref={searchInput} type="search" value={query} aria-label="Search a company or ticker"
            aria-controls="research-search-results" placeholder="Search a company or ticker..."
            className="min-w-0 flex-1 bg-transparent py-4 text-sm outline-none placeholder:text-muted sm:text-base"
            onChange={(event) => { setQuery(event.target.value); setPage(0); }}
            onKeyDown={(event) => {
              if (event.key === "ArrowDown" && matches.length) { event.preventDefault(); moveResult(0); }
            }} />
        </form>
        <div id="research-search-results" className="w-full max-w-[640px] text-left" aria-busy={searching}>
          {searching ? <ResearchSkeleton className="mt-2 h-12" /> : search.error ? (
            <ErrorState title="Search is unavailable" message={search.error} onRetry={search.reload} />
          ) : matches.length ? (
            <ul ref={searchResults} aria-label="Company search results" className={`${card} mt-2 max-h-60 overflow-y-auto p-2`}>
              {matches.map((company) => (
                <li key={company.listingId} className="flex items-center rounded-xl px-2 hover:bg-surface-hover">
                  {company.canOpen ? (
                    <>
                      <Link href={instrumentPath(company.symbol)} className="min-w-0 flex-1 rounded-lg py-2"
                        onKeyDown={(event) => {
                          if (event.key === "Escape") searchInput.current?.focus();
                          if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
                          event.preventDefault();
                          const links = Array.from(searchResults.current?.querySelectorAll("a") ?? []);
                          const index = links.indexOf(event.currentTarget);
                          if (event.key === "ArrowUp" && index === 0) searchInput.current?.focus();
                          else moveResult(index + (event.key === "ArrowDown" ? 1 : -1));
                        }}>
                        <CompanyIdentity company={company} detail={company.exchange ?? undefined} />
                      </Link>
                      {watchButton(company.symbol)}
                    </>
                  ) : (
                    <div className="min-w-0 flex-1 py-2">
                      <CompanyIdentity company={company} detail={[company.exchange, "Ticker-only actions unavailable"].filter(Boolean).join(" · ")} />
                    </div>
                  )}
                </li>
              ))}
            </ul>
          ) : term ? <p role="status" className="pt-2 text-center text-sm text-muted">No companies match your search.</p> : null}
        </div>
      </section>

      {(watchError || watchlist.error) && (
        <div role="alert" className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-danger-surface px-4 py-3 text-sm text-danger-text">
          {watchError ?? "Your watchlist is unavailable."}
          <button type="button" className="font-semibold underline" onClick={watchError ? () => setWatchError(null) : watchlist.reload}>{watchError ? "Dismiss" : "Retry"}</button>
        </div>
      )}

      <section aria-labelledby="research-continue" className="flex flex-col gap-3">
        <h2 id="research-continue" className="text-xl font-semibold tracking-tight">Continue your research</h2>
        {recent.error ? <ErrorState title="Could not load recent research" message={recent.error} onRetry={recent.reload} /> : recent.loading ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4" aria-busy="true">
            {Array.from({ length: 4 }, (_, i) => <ResearchSkeleton key={i} className="h-32" />)}
          </div>
        ) : recent.data?.length ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {recent.data.map(({ visit, company }) => {
              const thesis = theses.data?.items.find((item) => item.symbol === company.symbol && item.status !== "ARCHIVED")
                ?? theses.data?.items.find((item) => item.symbol === company.symbol);
              return <RecentCard key={company.symbol} company={company} visit={visit}
                thesis={thesis ? thesisLabels[thesis.needsReview ? "NEEDS_REVIEW" : thesis.status] : null} />;
            })}
          </div>
        ) : (
          <div className={`${card} flex flex-wrap items-center justify-between gap-3 px-5 py-5`}>
            <p className="text-sm text-muted">Companies you open will appear here.</p>
            <button type="button" className={textAction} onClick={() => searchInput.current?.focus()}>Find a company <ArrowRight size={15} aria-hidden="true" /></button>
          </div>
        )}
      </section>

      <section aria-labelledby="research-sectors" className="flex flex-col gap-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="research-sectors" className="text-xl font-semibold tracking-tight">Explore by sector</h2>
        </div>
        <p id="sector-availability" className="text-sm text-muted">Sector filters require verified classifications. The SEC listing feed supplies exchange information.</p>
        <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-6" aria-describedby="sector-availability">
          {sectors.map(({ icon: Icon, label }) => (
            <div key={label} className="flex min-h-17 items-center gap-2.5 rounded-xl bg-card px-3 py-2.5 text-sm font-semibold text-muted">
              <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-surface-raised text-link"><Icon size={16} strokeWidth={1.7} aria-hidden="true" /></span>
              <span className="min-w-0 flex-1 leading-snug">{label}</span>
            </div>
          ))}
        </div>
      </section>

      <section aria-labelledby="research-directory" className="flex flex-col gap-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 id="research-directory" className="w-fit rounded-md text-xl font-semibold tracking-tight">Discover companies</h2>
            <p className="mt-1 text-sm text-muted">Browse the SEC company catalog by name, ticker or exchange.</p>
          </div>
          <details className="relative">
            <summary className="flex cursor-pointer list-none items-center gap-2 rounded-lg bg-surface-raised px-3 py-2 text-sm font-semibold [&::-webkit-details-marker]:hidden">
              <SlidersHorizontal size={15} aria-hidden="true" /> Filters
            </summary>
            <div className={`${card} absolute right-0 z-10 mt-2 grid w-64 gap-3 bg-surface-raised p-4`}>
              <label className="grid gap-1 text-sm text-muted">Exchange
                <select className="w-full rounded-lg bg-card px-2 py-2 text-foreground" value={exchange}
                  onChange={(event) => { setExchange(event.target.value); setPage(0); }}>
                  <option value="">All exchanges</option>
                  {exchange && !directory.data?.exchanges.includes(exchange) && <option>{exchange}</option>}
                  {directory.data?.exchanges.map((option) => <option key={option}>{option}</option>)}
                </select>
              </label>
            </div>
          </details>
        </div>
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="rounded-lg bg-surface-selected px-3 py-2 font-semibold text-link">All companies</span>
          <span className="text-muted">Market-cap filters unavailable</span>
          {exchange && (
            <button type="button" className="rounded-lg bg-surface-raised px-3 py-2 font-semibold text-link"
              onClick={() => { setExchange(""); setPage(0); }}>Clear filter · {exchange}</button>
          )}
        </div>
        {(waiting || directory.loading) ? (
          <div aria-busy="true" className="flex flex-col gap-1">{[0, 1, 2].map((row) => <ResearchSkeleton key={row} className="h-12" />)}</div>
        ) : directory.error ? (
          <ErrorState title="Company catalog unavailable" message={directory.error} onRetry={directory.reload} />
        ) : directory.data?.items.length ? (
          <div className={`${card} overflow-hidden`}>
            <table className="w-full table-fixed text-left text-sm">
              <thead className="bg-surface-raised text-xs text-muted">
                <tr>
                  <th scope="col" className="px-4 py-3 sm:w-[44%]">Company</th>
                  <th scope="col" className="hidden px-2.5 sm:table-cell">Exchange</th>
                  <th scope="col" className="w-16 px-3 sm:w-24"><span className="sr-only">Watchlist</span></th>
                </tr>
              </thead>
              <tbody>
                {directory.data.items.map((company) => (
                  <tr key={company.listingId} className="relative hover:bg-surface-hover focus-within:bg-surface-hover">
                    <th scope="row" className="px-4 py-2.5 font-normal">
                      {company.canOpen ? (
                        <Link href={instrumentPath(company.symbol)} className="block rounded-lg after:absolute after:inset-0">
                          <CompanyIdentity company={company} detail={company.exchange ?? undefined} mobileDetail />
                        </Link>
                      ) : <CompanyIdentity company={company} detail="Ticker-only actions unavailable" />}
                    </th>
                    <td className="hidden px-2.5 text-muted sm:table-cell">{company.exchange ?? "—"}</td>
                    <td className="px-3">
                      <div className="flex items-center justify-end gap-1">
                        <div className="relative z-1">{company.canOpen && watchButton(company.symbol)}</div>
                        {company.canOpen && <ChevronRight size={15} className="hidden text-muted sm:block" aria-hidden="true" />}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {pageCount > 1 && <div className="flex items-center justify-end gap-1 px-3 py-2 text-xs text-muted">
              <button type="button" className={iconAction} aria-label="Previous page" disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}><ChevronLeft size={16} /></button>
              <span role="status">Page {currentPage + 1} of {pageCount}</span>
              <button type="button" className={iconAction} aria-label="Next page" disabled={currentPage + 1 >= pageCount} onClick={() => setPage(currentPage + 1)}><ChevronRight size={16} /></button>
            </div>}
          </div>
        ) : (
          <div className={`${card} p-5 text-sm text-muted`} role="status">
            {currentPage > 0 ? (
              <button type="button" className={textAction} onClick={() => setPage(currentPage - 1)}>Previous page</button>
            ) : "No catalog listings match your filters."}
          </div>
        )}
      </section>
    </div>
  );
}

function RecentCard({ company, visit, thesis }: { company: Company; visit: CompanyVisit; thesis: string | null }) {
  const paths = [instrumentFinancialsPath, instrumentValuationPath, instrumentResearchPath];
  const href = (paths[visit.maxSectionRank] ?? instrumentResearchPath)(company.symbol);
  const reviewed = new Set(visit.reviewedAreas).size;
  return (
    <article className={`${card} flex min-w-0 flex-col gap-3 p-4`}>
      <CompanyIdentity company={company} />
      <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
        <StatusDot color="var(--sapio-link)" />
        {reviewed ? `${reviewed} of 6 areas reviewed` : visit.maxSectionRank >= 3 ? "Research in progress" : "Exploring"}
      </div>
      {thesis && <p className="text-xs text-muted">{thesis}</p>}
      <div className="mt-auto flex flex-wrap items-center justify-between gap-2">
        <time dateTime={visit.lastViewedAt} className="text-xs text-muted">Viewed {dateFormat.format(new Date(visit.lastViewedAt))}</time>
        <Link href={href} className={textAction} aria-label={`Continue research on ${company.name}`}>Continue research <ArrowRight size={14} aria-hidden="true" /></Link>
      </div>
    </article>
  );
}

function CompanyIdentity({ company, detail, mobileDetail }: { company: Company; detail?: string; mobileDetail?: boolean }) {
  return (
    <span className="flex min-w-0 items-center gap-2.5">
      <span className="grid size-9 shrink-0 place-items-center overflow-hidden rounded-lg bg-surface-raised text-sm font-bold text-link" aria-hidden="true">
        {company.symbol.slice(0, 1)}
      </span>
      <span className="min-w-0">
        <span className="block truncate text-sm font-semibold">{company.name}</span>
        <span className="block truncate text-xs text-muted">
          {company.symbol}{detail && <span className={mobileDetail ? " sm:hidden" : undefined}> · {detail}</span>}
        </span>
      </span>
    </span>
  );
}
