import { api } from "@/lib/auth";
import { pageQuery, type Page } from "@/lib/page";

export type ThesisStatus = "DRAFT" | "ACTIVE" | "NEEDS_REVIEW" | "ARCHIVED";

export type Thesis = {
  id: number;
  title: string;
  symbol: string | null;
  thesisBody: string;
  invalidation: string | null;
  /** The thesis editor's structured content (reasons, drivers, risks, snapshot). */
  points: string | null;
  status: ThesisStatus;
  /** Also true for a saved thesis whose last confirmation went stale. */
  needsReview: boolean;
  createdAt: string;
  updatedAt: string | null;
};

/** `NEEDS_REVIEW` is set by reviews only, so it cannot be sent. */
export type ThesisInput = {
  title: string;
  symbol?: string;
  thesisBody: string;
  invalidation?: string;
  points?: string;
  status: Exclude<ThesisStatus, "NEEDS_REVIEW">;
};

export const THESIS_PAGE_SIZE = 20;
/** Largest page the API serves; used where every thesis must be looked up by symbol. */
export const THESIS_LOOKUP_SIZE = 100;

export async function listTheses(page = 0, size = THESIS_PAGE_SIZE, signal?: AbortSignal) {
  return api<Page<Thesis>>(`/api/theses?${pageQuery(page, size)}`, { signal });
}

export async function findThesisForSymbol(symbol: string, signal?: AbortSignal) {
  const params = pageQuery(0, 1);
  params.set("symbol", symbol);
  const page = await api<Page<Thesis>>(`/api/theses?${params}`, { signal });
  return page.items[0] ?? null;
}

export type ThesisSummary = {
  count: number;
  needingReview: number;
};

export async function getThesisSummary(signal?: AbortSignal) {
  return api<ThesisSummary>("/api/theses/summary", { signal });
}

export async function createThesis(input: ThesisInput) {
  return api<Thesis>("/api/theses", {
    method: "POST",
    body: JSON.stringify(input),
  });
}

export async function updateThesis(id: number, input: ThesisInput) {
  return api<Thesis>(`/api/theses/${id}`, {
    method: "PUT",
    body: JSON.stringify(input),
  });
}

export async function deleteThesis(id: number) {
  return api<void>(`/api/theses/${id}`, { method: "DELETE" });
}

export type ReviewVerdict = "STILL_VALID" | "WATCHING" | "INVALIDATED";

export type ThesisReview = {
  id: number;
  verdict: ReviewVerdict;
  note: string | null;
  createdAt: string;
};

export type ThesisReviewInput = {
  verdict: ReviewVerdict;
  note?: string;
};

export async function listThesisReviews(thesisId: number, signal?: AbortSignal) {
  return api<ThesisReview[]>(`/api/theses/${thesisId}/reviews`, { signal });
}

export async function createThesisReview(thesisId: number, input: ThesisReviewInput) {
  return api<ThesisReview>(`/api/theses/${thesisId}/reviews`, {
    method: "POST",
    body: JSON.stringify(input),
  });
}

export type ThesisDraft = {
  symbol: string;
  content: string;
  updatedAt: string;
};

/** The autosaved working copy of a thesis not saved yet, or null when there is none. */
export async function getThesisDraft(symbol: string, signal?: AbortSignal) {
  const draft = await api<ThesisDraft | undefined>(`/api/thesis-drafts/${encodeURIComponent(symbol)}`, { signal });
  return draft ?? null;
}

export async function saveThesisDraft(symbol: string, content: string) {
  return api<ThesisDraft>(`/api/thesis-drafts/${encodeURIComponent(symbol)}`, {
    method: "PUT",
    body: JSON.stringify({ content }),
  });
}
