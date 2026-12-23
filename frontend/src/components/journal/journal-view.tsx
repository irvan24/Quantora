"use client";

import { FormEvent, useState } from "react";
import { Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { fieldClass } from "@/components/ui/field";
import { formatDateTime } from "@/lib/format";
import { createJournalEntry, deleteJournalEntry, listJournalEntries } from "@/lib/journal";
import { appendPage } from "@/lib/page";
import { useApiQuery } from "@/lib/use-api-query";

export function JournalView() {
  const journal = useApiQuery("journal", (signal) => listJournalEntries(0, signal), "Could not load journal.");
  const [body, setBody] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const entries = journal.data?.items ?? [];
  const shownError = error ?? journal.error;

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      const entry = await createJournalEntry(body);
      journal.setData((current) => current && { ...current, items: [entry, ...current.items], totalItems: current.totalItems + 1 });
      setBody("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save entry.");
    } finally {
      setSubmitting(false);
    }
  }

  async function onDelete(id: number) {
    try {
      await deleteJournalEntry(id);
      journal.setData(
        (current) => current && { ...current, items: current.items.filter((entry) => entry.id !== id), totalItems: current.totalItems - 1 },
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not delete entry.");
    }
  }

  async function loadMore() {
    if (!journal.data) {
      return;
    }
    setLoadingMore(true);
    setError(null);
    try {
      const next = await listJournalEntries(journal.data.page + 1);
      journal.setData((current) => appendPage(current, next));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load older entries.");
    } finally {
      setLoadingMore(false);
    }
  }

  return (
    <div className="mx-auto flex w-full max-w-[720px] flex-col gap-10 px-4 py-10 sm:px-8 sm:py-14">
      <header>
        <h1 className="text-[34px] font-light tracking-[-0.02em] text-foreground">Journal</h1>
        <p className="mt-3 text-[15px] leading-relaxed text-muted">
          A quiet log of decisions, doubts, and reviews — for you, not the market.
        </p>
      </header>

      {shownError ? <p className="text-[13px] text-danger-text">{shownError}</p> : null}

      <form onSubmit={onSubmit} className="flex flex-col gap-3">
        <textarea
          className={`${fieldClass} min-h-[100px] resize-y`}
          placeholder="What did you decide, notice, or question today?"
          value={body}
          onChange={(e) => setBody(e.target.value)}
          required
          maxLength={2000}
        />
        <Button type="submit" disabled={submitting} className="self-start px-5 py-2.5 text-sm">
          {submitting ? "Saving…" : "Add entry"}
        </Button>
      </form>

      <section>
        {journal.loading ? (
          <div className="flex animate-pulse flex-col gap-3" aria-busy="true" aria-live="polite">
            {Array.from({ length: 3 }).map((_, i) => (
              <div key={i} className="h-[76px] rounded-xl border border-edge bg-card" />
            ))}
          </div>
        ) : entries.length === 0 ? (
          journal.error ? null : <p className="text-sm text-muted">No entries yet.</p>
        ) : (
          <ul className="flex flex-col gap-3">
            {entries.map((entry) => (
              <li key={entry.id} className="rounded-xl border border-edge bg-card px-5 py-4">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <div className="text-[12px] text-dim">{formatDateTime(entry.createdAt) ?? ""}</div>
                    <p className="mt-2 text-[14px] leading-relaxed text-foreground whitespace-pre-wrap">{entry.body}</p>
                  </div>
                  <button
                    type="button"
                    onClick={() => onDelete(entry.id)}
                    className="shrink-0 rounded-lg p-2 text-dim hover:bg-tooltip hover:text-foreground"
                    aria-label="Delete entry"
                  >
                    <Trash2 size={16} strokeWidth={1.7} />
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
        {journal.data?.hasNext ? (
          <Button variant="secondary" onClick={loadMore} disabled={loadingMore} className="mt-4 px-4 py-2 text-[13.5px]">
            {loadingMore ? "Loading…" : "Show older entries"}
          </Button>
        ) : null}
      </section>
    </div>
  );
}
