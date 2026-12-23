"use client";

import { useEffect } from "react";
import { api } from "@/lib/auth";

export type ResearchSection = "OVERVIEW" | "FINANCIALS" | "VALUATION" | "RESEARCH";

export type ResearchArea = "BUSINESS" | "GROWTH" | "PROFIT" | "HEALTH" | "VALUATION" | "RISKS";

export type CompanyVisit = {
  symbol: string;
  maxSectionRank: number;
  viewCount: number;
  firstViewedAt: string;
  lastViewedAt: string;
  reviewedAreas: ResearchArea[];
};

export type ResearchProgress = {
  symbol: string;
  reviewedAreas: ResearchArea[];
};

export const RESEARCH_SECTIONS: ResearchSection[] = ["OVERVIEW", "FINANCIALS", "VALUATION", "RESEARCH"];

export async function listResearchVisits(signal?: AbortSignal) {
  return api<CompanyVisit[]>("/api/research/visits", { signal });
}

export async function recordResearchVisit(symbol: string, section: ResearchSection) {
  return api<CompanyVisit>("/api/research/visits", {
    method: "POST",
    body: JSON.stringify({ symbol, section }),
  });
}

export async function getResearchProgress(symbol: string, signal?: AbortSignal) {
  return api<ResearchProgress>(`/api/research/progress/${encodeURIComponent(symbol)}`, { signal });
}

export async function saveResearchProgress(symbol: string, reviewedAreas: ResearchArea[]) {
  return api<ResearchProgress>(`/api/research/progress/${encodeURIComponent(symbol)}`, {
    method: "PUT",
    body: JSON.stringify({ reviewedAreas }),
  });
}

/**
 * Fire-and-forget: a missed visit only means slightly stale "continue your research"
 * data, so a network failure here must never block or break the company page.
 * A null section records nothing (tabs that are not part of the research steps).
 */
export function useRecordResearchVisit(symbol: string | null, section: ResearchSection | null) {
  useEffect(() => {
    if (!symbol || !section) {
      return;
    }
    recordResearchVisit(symbol, section).catch(() => {});
  }, [symbol, section]);
}
