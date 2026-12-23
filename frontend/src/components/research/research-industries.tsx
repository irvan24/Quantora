"use client";

import Link from "next/link";
import {
  ArrowRight, Building2, ChevronDown, CircuitBoard, Factory, Fuel, HeartPulse,
  Landmark, Layers3, RadioTower, ShoppingBag, ShoppingBasket, Zap,
} from "lucide-react";
import { ResearchSkeleton } from "@/components/research/research-skeleton";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/auth";
import { useApiQuery } from "@/lib/use-api-query";
import { ResearchSpaceHeading } from "@/components/research/research-space-heading";

import { industryPath, type IndustrySummary } from "@/lib/industries";

type Sector = {
  id: string;
  name: string;
  industries: IndustrySummary[];
};

const sectorIcons: Partial<Record<string, typeof Building2>> = {
  technology: CircuitBoard, financials: Landmark, healthcare: HeartPulse, energy: Fuel,
  industrials: Factory, "consumer-discretionary": ShoppingBag, "consumer-staples": ShoppingBasket,
  "real-estate": Building2, utilities: Zap, materials: Layers3, "communication-services": RadioTower,
};

export function ResearchIndustries({ selection }: { selection?: string }) {
  const directory = useApiQuery("industries", (signal) => api<Sector[]>("/api/industries", { signal }));
  const selectedIndustry = directory.data?.flatMap((sector) => sector.industries).find((industry) => industry.slug === selection);
  return (
    <>
      <ResearchSpaceHeading title="Industries" description="Start with a broad sector, then narrow your focus to the kinds of businesses within it." />
      {selectedIndustry ? <IndustryCompanies industry={selectedIndustry} /> : null}
      {selection && directory.data && !selectedIndustry ? (
        <p className="text-sm text-muted" role="status">That industry is unavailable. Choose an industry below.</p>
      ) : null}
      <section aria-labelledby="industry-sectors">
        <h2 id="industry-sectors" className="text-lg font-semibold">Explore sectors</h2>
        {directory.loading && <ResearchSkeleton className="mt-3 h-28 w-full" />}
        {directory.error && (
          <div className="mt-3 flex flex-wrap items-center gap-3 text-sm text-muted" role="status">
            <p>The sector directory could not be loaded.</p>
            <Button variant="quiet" className="px-3 py-1.5" onClick={directory.reload}>Try again</Button>
          </div>
        )}
        <div className="mt-3 grid items-start gap-2.5 sm:grid-cols-2">
          {directory.data?.map(({ id, name, industries }) => {
            const Icon = sectorIcons[id] ?? Building2;
            return (
            <details key={id} open={industries.some((industry) => industry.slug === selection) || undefined} className="group rounded-xl bg-card">
              <summary className="flex cursor-pointer list-none items-center gap-3 rounded-xl px-4 py-3 hover:bg-surface-hover motion-safe:transition-colors [&::-webkit-details-marker]:hidden">
                <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-surface-raised text-link">
                  <Icon size={16} strokeWidth={1.7} aria-hidden="true" />
                </span>
                <span className="flex-1 text-sm font-semibold">{name}</span>
                <ChevronDown size={16} className="shrink-0 text-dim group-open:rotate-180 motion-safe:transition-transform" aria-hidden="true" />
              </summary>
              <div className="px-4 pt-1 pb-4 pl-[60px] text-sm">
                {industries.length === 0 ? <p className="text-xs text-muted">No industry profiles yet.</p> : (
                  <ul className="space-y-2">
                    {industries.map((industry) => (
                      <li key={industry.id} className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
                        <Link href={industryPath(industry.slug)} aria-current={industry.slug === selection ? "page" : undefined}
                          className="rounded-sm font-medium text-link hover:text-link-hover focus-visible:outline-2 focus-visible:outline-offset-2">
                          {industry.name}
                        </Link>
                        <span className="text-xs text-muted">{industry.status === "PUBLISHED" ? "Published" : "In preparation"}</span>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </details>
            );
          })}
        </div>
      </section>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
        <p className="text-muted">The company directory can currently filter by exchange.</p>
        <Link href="/research/companies" className="inline-flex items-center gap-1.5 rounded text-link hover:text-link-hover">
          Browse companies <ArrowRight size={15} aria-hidden="true" />
        </Link>
      </div>
    </>
  );
}

type AssociatedCompany = {
  listing: { listingId: string; symbol: string; name: string; exchange: string | null };
  companyPath: string | null;
};

function IndustryCompanies({ industry }: { industry: IndustrySummary }) {
  const companies = useApiQuery(industry.slug, (signal) =>
    api<AssociatedCompany[]>(`/api/industries/${encodeURIComponent(industry.slug)}/companies`, { signal }),
  );
  return (
    <section aria-labelledby="industry-companies" className="grid gap-3 rounded-2xl bg-card p-5">
      <div>
        <h2 id="industry-companies" className="text-lg font-semibold">Companies in {industry.name}</h2>
        <p className="mt-1 text-sm text-muted">
          Verified SEC catalog examples{industry.status === "DRAFT" ? " · Industry profile in preparation" : ""}
        </p>
      </div>
      {companies.loading ? <div role="status"><span className="sr-only">Loading associated companies</span><ResearchSkeleton className="h-12 w-full" /></div> : null}
      {companies.error ? (
        <div className="flex flex-wrap items-center gap-3 text-sm text-muted" role="status">
          <p>Associated companies could not be loaded.</p>
          <Button variant="quiet" className="px-3 py-1.5" onClick={companies.reload}>Try again</Button>
        </div>
      ) : null}
      {!companies.error && companies.data?.length === 0 ? <p className="text-sm text-muted">No verified listings are available for this industry.</p> : null}
      {companies.data?.length ? (
        <ul className="grid gap-2">
          {companies.data.map(({ listing, companyPath }) => (
            <li key={listing.listingId}>
              {companyPath ? (
                <Link href={companyPath} className="flex items-center justify-between gap-3 rounded-xl bg-surface-raised px-4 py-3 hover:bg-surface-hover focus-visible:outline-2 focus-visible:outline-offset-2">
                  <CompanyLabel listing={listing} />
                  <ArrowRight size={16} className="shrink-0 text-link" aria-hidden="true" />
                </Link>
              ) : (
                <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-surface-raised px-4 py-3">
                  <CompanyLabel listing={listing} />
                  <span className="text-xs text-muted">Listing cannot be opened</span>
                </div>
              )}
            </li>
          ))}
        </ul>
      ) : null}
    </section>
  );
}

function CompanyLabel({ listing }: { listing: AssociatedCompany["listing"] }) {
  return (
    <span className="grid min-w-0 gap-1">
      <span className="break-words text-sm font-semibold text-foreground">{listing.name}</span>
      <span className="text-xs text-muted">{[listing.symbol, listing.exchange].filter(Boolean).join(" · ")}</span>
    </span>
  );
}
