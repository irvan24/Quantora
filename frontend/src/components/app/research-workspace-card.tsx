"use client";

import { FilePenLine, Search, X, type LucideIcon } from "lucide-react";
import Link from "next/link";
import { useId, useRef, useState } from "react";
import { InstrumentSearch } from "@/components/app/instrument-search";
import { CompanyMark } from "@/components/company/company-identity";
import { Button, buttonClass } from "@/components/ui/button";
import { formatShortDate } from "@/lib/format";
import { getInstrument, instrumentPath, instrumentThesisPath } from "@/lib/instruments";
import { listResearchVisits } from "@/lib/research";
import { useApiQuery } from "@/lib/use-api-query";

const focus = "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-outline-accent";
const transition = "transition-colors duration-150 motion-reduce:transition-none";
const textAction = `inline-flex min-h-7 w-fit items-center gap-1.5 rounded-sm text-xs font-semibold text-chart-accent! hover:text-foreground! ${focus} ${transition}`;
const tile = `group flex min-w-0 flex-col items-start gap-2 rounded-xl bg-app-background px-3 py-3 text-left hover:bg-hairline active:bg-edge sm:px-4 ${focus} ${transition}`;
const tileGrid = "grid grid-cols-2 gap-3";

async function loadRecentCompanies(signal: AbortSignal) {
  const visits = await listResearchVisits(signal);
  // The visits endpoint returns one entry per company, newest first.
  return Promise.all(visits.slice(0, 3).map(async ({ symbol, lastViewedAt }) => {
    const company = await getInstrument(symbol, signal).catch(() => null);
    return { symbol, lastViewedAt, name: company?.name || symbol };
  }));
}

export function ResearchWorkspaceCard({ userId }: { userId: number }) {
  const headingId = useId();
  const dialogTitleId = useId();
  const dialogRef = useRef<HTMLDialogElement>(null);
  const [pickerOpen, setPickerOpen] = useState(false);
  const { data: recent, error, loading, reload } = useApiQuery(
    `dashboard-research:${userId}`,
    loadRecentCompanies,
    "Could not load recent research.",
  );

  function openThesisPicker() {
    dialogRef.current?.showModal();
    setPickerOpen(true);
  }

  return (
    <section aria-labelledby={headingId} className="flex min-h-56 flex-col rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <h2 id={headingId} className="text-[17px] font-medium text-foreground">Research workspace</h2>
        <Link href="/research" className={textAction}>
          View research
        </Link>
      </div>

      <div className="mt-3 flex flex-1 flex-col justify-center" aria-busy={loading}>
        {loading ? (
          <div>
            <p role="status" className="sr-only">Loading recent research…</p>
            <div aria-hidden="true" className={`${tileGrid} motion-safe:animate-pulse`}>
              {[0, 1].map((item) => (
                <div key={item} className="space-y-2 rounded-xl bg-app-background p-3 sm:p-4">
                  <div className="size-8 rounded-lg bg-edge" />
                  <div className="h-3 w-24 max-w-full rounded-full bg-edge" />
                  <div className="h-2 w-32 max-w-full rounded-full bg-edge" />
                  <div className="h-2 w-16 max-w-full rounded-full bg-edge" />
                </div>
              ))}
            </div>
          </div>
        ) : recent && recent.length > 0 ? (
          <>
            <h3 className="text-xs font-semibold text-muted">Recently explored</h3>
            <ul className="mt-1">
              {recent.map(({ symbol, name, lastViewedAt }) => {
                const visitDate = formatShortDate(lastViewedAt);
                return (
                  <li key={symbol}>
                    <Link href={instrumentPath(symbol)} className={`grid min-h-10 grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-2 rounded-lg px-1 hover:bg-hairline active:bg-edge sm:gap-3 ${focus} ${transition}`}>
                      <span aria-hidden="true"><CompanyMark symbol={symbol} name={name} size={28} /></span>
                      <span className="min-w-0">
                        <span className="block truncate text-[13px] leading-4 font-semibold text-foreground" title={name}>{name}</span>
                        <span className="block truncate text-[11px] leading-4 text-muted">{symbol}</span>
                      </span>
                      {visitDate ? (
                        <time dateTime={lastViewedAt} className="text-right text-[11px] leading-4 text-muted">
                          <span className="sr-only">Last visited </span>{visitDate}
                        </time>
                      ) : <span aria-hidden="true" />}
                    </Link>
                  </li>
                );
              })}
            </ul>
            <div className="mt-2 flex flex-wrap items-center gap-2">
              <Link href="/research" className={buttonClass("quiet", `inline-flex min-h-8 items-center gap-1.5 px-2.5 text-xs ${focus} ${transition}`)}>
                <Search aria-hidden="true" className="size-3.5 text-chart-accent" /> Explore companies
              </Link>
              <Button variant="quiet" className={`inline-flex min-h-8 items-center gap-1.5 px-2.5 text-xs ${focus} ${transition}`} onClick={openThesisPicker}>
                <FilePenLine aria-hidden="true" className="size-3.5 text-chart-accent" /> New thesis
              </Button>
            </div>
          </>
        ) : (
          <>
            {error && (
              <div className="mb-2 flex flex-wrap items-center gap-x-2">
                <p role="status" className="text-xs text-muted">Could not load recent research.</p>
                <button type="button" className={textAction} onClick={reload}>Try again</button>
              </div>
            )}
            <div className={tileGrid}>
              <Link href="/research" className={tile}>
                <ActionContent icon={Search} title="Explore companies" description="Discover businesses and understand their financials." action="Explore" />
              </Link>
              <button type="button" className={tile} onClick={openThesisPicker}>
                <ActionContent icon={FilePenLine} title="Create a thesis" description="Structure your research and document your reasoning." action="Get started" />
              </button>
            </div>
          </>
        )}
      </div>

      <dialog ref={dialogRef} aria-labelledby={dialogTitleId} onClose={() => setPickerOpen(false)}
        className="fixed inset-0 m-auto w-[min(26rem,calc(100%-2rem))] overflow-visible rounded-2xl border-0 bg-card p-5 text-foreground backdrop:bg-black/60"
      >
        <div className="mb-3 flex items-center justify-between gap-3">
          <h3 id={dialogTitleId} className="text-lg font-semibold">Create a thesis</h3>
          <Button variant="quiet" aria-label="Close company picker" onClick={() => dialogRef.current?.close()} className={`grid size-8 shrink-0 place-items-center ${focus} ${transition}`}>
            <X aria-hidden="true" className="size-4" />
          </Button>
        </div>
        {pickerOpen && (
          <InstrumentSearch
            placeholder="Search a company or ticker…"
            autoFocus
            toPath={(symbol) => {
              dialogRef.current?.close();
              return instrumentThesisPath(symbol);
            }}
          />
        )}
      </dialog>
    </section>
  );
}

function ActionContent({ icon: Icon, title, description, action }: { icon: LucideIcon; title: string; description: string; action: string }) {
  return (
    <>
      <span className="grid size-8 place-items-center rounded-lg bg-primary text-chart-accent">
        <Icon aria-hidden="true" className="size-4" />
      </span>
      <span className="text-sm leading-tight font-semibold text-foreground">{title}</span>
      <span className="text-xs leading-relaxed text-muted">{description}</span>
      <span className="mt-auto text-xs font-semibold text-chart-accent underline-offset-4 group-hover:underline">
        {action}
      </span>
    </>
  );
}
