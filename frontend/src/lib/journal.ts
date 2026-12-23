import { api } from "@/lib/auth";
import { pageQuery, type Page } from "@/lib/page";

export type JournalEntry = {
  id: number;
  body: string;
  createdAt: string;
};

export const JOURNAL_PAGE_SIZE = 20;

export async function listJournalEntries(page = 0, signal?: AbortSignal) {
  return api<Page<JournalEntry>>(`/api/journal?${pageQuery(page, JOURNAL_PAGE_SIZE)}`, { signal });
}

export async function createJournalEntry(body: string) {
  return api<JournalEntry>("/api/journal", {
    method: "POST",
    body: JSON.stringify({ body }),
  });
}

export async function deleteJournalEntry(id: number) {
  return api<void>(`/api/journal/${id}`, { method: "DELETE" });
}
