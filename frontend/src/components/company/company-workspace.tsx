"use client";

import { useRouter, useSelectedLayoutSegments } from "next/navigation";
import { useEffect } from "react";
import { CompanyProvider } from "@/components/company/company-context";
import { CompanyIdentity, type CompanyTab } from "@/components/company/company-identity";
import { CompanySkeleton } from "@/components/company/company-skeleton";
import { getInstrument, instrumentPath } from "@/lib/instruments";
import { useRecordResearchVisit, type ResearchSection } from "@/lib/research";
import { useApiQuery } from "@/lib/use-api-query";

/**
 * Loads the company once for all of its tabs. Switching tabs keeps this mounted, so the
 * header, tabs and profile stay on screen instead of flashing a skeleton on every tab.
 */
export function CompanyWorkspace({ symbol, children }: { symbol: string; children: React.ReactNode }) {
  const router = useRouter();
  const segments = useSelectedLayoutSegments();
  const tab = tabOf(segments);
  const query = useApiQuery(`company:${symbol}`, (signal) => getInstrument(symbol, signal), "Could not load this company.");
  const company = query.data;

  // A ticker can resolve to the main listing under another symbol: keep the URL canonical.
  const canonicalPath =
    company && company.symbol && company.symbol.toUpperCase() !== symbol.trim().toUpperCase()
      ? [instrumentPath(company.symbol), ...segments].join("/")
      : null;
  useEffect(() => {
    if (canonicalPath) {
      router.replace(canonicalPath);
    }
  }, [canonicalPath, router]);

  useRecordResearchVisit(company?.symbol ?? null, sectionOf(segments));

  if (query.loading) {
    return <CompanySkeleton />;
  }

  if (!company) {
    return (
      <div className="px-4 py-10 sm:px-10 sm:py-14">
        <h1 className="text-[28px] font-light tracking-tight text-foreground">Company not found</h1>
        <p className="mt-3 max-w-[46ch] text-[15px] leading-relaxed text-muted">
          {query.error ?? "We could not find that company."} Search the company name and pick the main listing.
        </p>
      </div>
    );
  }

  const thesis = tab === "thesis";
  return (
    <CompanyProvider value={company}>
      <div
        className={`mx-auto flex w-full flex-col gap-7 px-4 pt-3 sm:px-10 ${thesis ? "max-w-[1240px] pb-14" : "max-w-[1320px] pb-12"}`}
      >
        <CompanyIdentity company={company} tab={tab} />
        {children}
      </div>
    </CompanyProvider>
  );
}

function tabOf(segments: string[]): CompanyTab {
  const first = segments[0];
  return first === "business" || first === "financials" || first === "valuation" || first === "research" || first === "thesis" ? first : "overview";
}

/** The research steps a tab counts towards; the full filings view and the thesis are not steps. */
function sectionOf(segments: string[]): ResearchSection | null {
  if (segments.length === 0) {
    return "OVERVIEW";
  }
  if (segments.length > 1) {
    return null;
  }
  return SECTION_BY_TAB[segments[0]] ?? null;
}

const SECTION_BY_TAB: Record<string, ResearchSection> = {
  financials: "FINANCIALS",
  valuation: "VALUATION",
  research: "RESEARCH",
};
