"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { StatusDot } from "@/components/ui/status-dot";
import {
  instrumentFinancialsPath, instrumentResearchPath, instrumentValuationPath,
  lookupCatalogCompanies, type CatalogListing,
} from "@/lib/instruments";
import { listResearchVisits, type CompanyVisit } from "@/lib/research";
import { listTheses, THESIS_LOOKUP_SIZE } from "@/lib/theses";
import { useApiQuery } from "@/lib/use-api-query";
import { ResearchSkeleton } from "./research-skeleton";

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

const card = "rounded-2xl bg-card";
const textAction = "inline-flex items-center gap-1.5 rounded-md text-sm font-semibold text-link hover:text-link-hover";
const thesisLabels = { ACTIVE: "Active thesis", DRAFT: "Thesis draft", NEEDS_REVIEW: "Thesis needs review", ARCHIVED: "Thesis archived" };

const dateFormat = new Intl.DateTimeFormat("en-US", { dateStyle: "medium" });

export function ResearchResume() {
  const recent = useApiQuery("research-recent", loadRecent);
  const theses = useApiQuery("research-theses", (signal) => listTheses(0, THESIS_LOOKUP_SIZE, signal));
  return (
      <section aria-labelledby="research-continue" className="flex flex-col gap-3">
        <h2 id="research-continue" className="text-xl font-semibold tracking-tight">Continue your research</h2>
        {recent.error ? (
          <div role="status" className={`${card} flex flex-wrap items-center justify-between gap-3 p-4 text-sm text-muted`}>
            Recent research is unavailable.
            <button type="button" className={textAction} onClick={recent.reload}>Try again</button>
          </div>
        ) : recent.loading ? (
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
            <p className="text-sm text-muted">Open a company to start exploring. You can pick up where you left off here.</p>
            <Link href="/research/companies" className={textAction}>Browse companies <ArrowRight size={15} aria-hidden="true" /></Link>
          </div>
        )}
      </section>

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

function CompanyIdentity({ company }: { company: Company }) {
  return (
    <span className="flex min-w-0 items-center gap-2.5">
      <span className="grid size-9 shrink-0 place-items-center overflow-hidden rounded-lg bg-surface-raised text-sm font-bold text-link" aria-hidden="true">
        {company.symbol.slice(0, 1)}
      </span>
      <span className="min-w-0">
        <span className="block truncate text-sm font-semibold">{company.name}</span>
        <span className="block truncate text-xs text-muted">
          {company.symbol}{company.exchange && ` · ${company.exchange}`}
        </span>
      </span>
    </span>
  );
}
