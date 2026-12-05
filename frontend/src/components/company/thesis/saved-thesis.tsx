"use client";

import Link from "next/link";
import { formatShortDate } from "@/lib/format";
import { instrumentFinancialsPath, instrumentResearchPath } from "@/lib/instruments";
import {
  VERDICT_OPTIONS,
  verdictDot,
  verdictLabel,
  type Insight,
  type Point,
  type ValuationSnapshot,
} from "@/components/company/thesis/thesis-model";
import type { ThesisReviews } from "@/components/company/thesis/use-thesis-reviews";

/** Read view of an active thesis, with its review history and the form to log a review. */
export function SavedThesis({
  view,
  why,
  drivers,
  risks,
  conditions,
  createdAt,
  needsReview,
  snapshot,
  snapshotFrozen,
  watching,
  insights,
  onEdit,
  reviews,
}: {
  view: string;
  why: Point[];
  drivers: Point[];
  risks: Point[];
  conditions: Point[];
  createdAt: string | null;
  needsReview: boolean;
  snapshot: ValuationSnapshot;
  snapshotFrozen: boolean;
  watching: { label: string; value: string }[];
  insights: Insight[];
  onEdit: () => void;
  reviews: ThesisReviews;
}) {
  const history = reviews.reviews;
  const lastReviewed = history.length > 0 ? formatShortDate(history[0].createdAt) : null;
  const figures = [
    ["Price", snapshot.price],
    ["P/E", snapshot.pe],
    ["Forward P/E", snapshot.forwardPe],
    ["Price / FCF", snapshot.priceToFcf],
    ["Date", snapshot.date],
  ].filter((item): item is [string, string] => Boolean(item[1]));

  return (
    <>
      <div className="flex flex-wrap items-end gap-x-6 gap-y-4 pb-6">
        <div className="min-w-0 flex-[1_1_320px]">
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-[28px] font-normal tracking-[-0.02em] text-foreground">Your thesis</h2>
            {needsReview ? (
              <span className="rounded-md bg-[rgba(201,176,142,0.12)] px-2 py-0.5 text-[11.5px] font-semibold text-[#C9B08E]">Needs review</span>
            ) : (
              <span className="rounded-md bg-[rgba(91,106,203,0.14)] px-2 py-0.5 text-[11.5px] font-semibold text-link-hover">Active</span>
            )}
          </div>
          <div className="mt-2 flex flex-wrap gap-2 text-[13px] text-soft">
            <span>Created {createdAt ?? "—"}</span>
            <span className="text-[#484D55]">·</span>
            <span>Last reviewed {lastReviewed ?? "—"}</span>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <a href="#thesis-review" className="inline-flex h-9 items-center rounded-[9px] bg-[rgba(91,106,203,0.16)] px-4 text-[13.5px] font-semibold text-[#C3CBF0] hover:bg-[rgba(91,106,203,0.24)] hover:text-foreground">
            Review thesis
          </a>
          <button type="button" onClick={onEdit} className="h-9 rounded-[9px] border border-edge px-4 text-[13.5px] font-medium text-secondary hover:bg-[#14171B] hover:text-foreground">
            Edit
          </button>
        </div>
      </div>

      <section className="border-t border-hairline py-8">
        <h3 className="text-xs font-semibold tracking-[0.14em] text-subtle uppercase">My view</h3>
        <p className="mt-3.5 max-w-[680px] text-[19px] leading-relaxed tracking-[-0.005em] text-foreground">{view}</p>
      </section>

      {why.length > 0 ? (
        <section className="border-t border-hairline py-7">
          <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">Why I believe this</h3>
          <div className="mt-3.5 flex flex-col">
            {why.map((point) => (
              <div key={point.id} className="flex items-baseline gap-3.5 py-2.5">
                <span className="h-[5px] w-[5px] shrink-0 translate-y-[-3px] rounded-full bg-dim" />
                <span className="min-w-0 flex-1 text-[15px] leading-relaxed text-[#DCDDD8]">{point.text}</span>
                {point.source ? <SourceMark label={insights.find((item) => item.id === point.source)?.area ?? "Filings"} /> : null}
              </div>
            ))}
          </div>
        </section>
      ) : null}

      {drivers.length > 0 ? (
        <section className="border-t border-hairline py-7">
          <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">Key assumptions</h3>
          <p className="mt-1 text-[13.5px] text-dim">What must remain true for this thesis to hold.</p>
          <div className="mt-4 flex flex-col gap-4">
            {drivers.map((point, index) => (
              <div key={point.id} className="flex gap-3.5">
                <span className="w-5 shrink-0 text-xs font-semibold text-faint">A{index + 1}</span>
                <p className="text-[15px] font-semibold text-foreground">{point.text}</p>
              </div>
            ))}
          </div>
        </section>
      ) : null}

      {risks.length > 0 ? (
        <section className="border-t border-hairline py-7">
          <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">Risks</h3>
          <div className="mt-3 flex flex-col">
            {risks.map((point) => (
              <div key={point.id} className="flex items-baseline gap-3.5 py-2.5">
                <span className="h-0.5 w-2 shrink-0 translate-y-[-3px] rounded-sm bg-[#B89A74]" />
                <span className="text-[15px] leading-relaxed text-[#DCDDD8]">{point.text}</span>
              </div>
            ))}
          </div>
        </section>
      ) : null}

      {conditions.length > 0 ? (
        <section className="mt-1 rounded-2xl border border-[#1E2330] bg-card px-6 py-[22px]">
          <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">What could prove me wrong</h3>
          <p className="mt-1 text-[13.5px] text-dim">Signals that would make me reconsider the thesis.</p>
          <div className="mt-4 flex flex-col">
            {conditions.map((point) => (
              <div key={point.id} className="flex items-baseline gap-3.5 border-t border-[#181C22] py-2.5">
                <span className="text-xs font-semibold text-link">If</span>
                <span className="text-[14.5px] leading-relaxed text-[#DCDDD8]">{point.text}</span>
              </div>
            ))}
          </div>
        </section>
      ) : null}

      {watching.length > 0 ? (
        <section className="mt-8 border-t border-hairline py-7">
          <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">What I’m watching</h3>
          <div className="mt-4 grid grid-cols-[repeat(auto-fit,minmax(150px,1fr))] gap-2">
            {watching.map((item) => (
              <div key={item.label} className="rounded-[10px] bg-card px-4 py-3">
                <div className="text-[12.5px] text-dim">{item.label}</div>
                <div className="mt-1.5 flex items-baseline gap-1.5">
                  <span className="text-[11.5px] text-faint">Latest</span>
                  <span className="text-base font-semibold text-foreground">{item.value}</span>
                </div>
              </div>
            ))}
          </div>
        </section>
      ) : null}

      {figures.length > 0 ? (
        <section className="border-t border-hairline py-7">
          <div className="flex flex-wrap items-baseline justify-between gap-3">
            <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">{snapshotFrozen ? "Valuation at thesis creation" : "Valuation"}</h3>
            <span className="text-xs text-subtle">{snapshotFrozen ? "Snapshot · not updated" : "Latest"}</span>
          </div>
          <div className="mt-4 flex flex-wrap">
            {figures.map(([label, value], index) => (
              <div key={label} className={`pr-7 ${index < figures.length - 1 ? "mr-7 border-r border-hairline" : ""}`}>
                <div className="text-xs text-soft">{label}</div>
                <div className="mt-1 text-[15px] font-semibold text-[#DCDDD8]">{value}</div>
              </div>
            ))}
          </div>
        </section>
      ) : null}

      <ReviewHistory createdAt={createdAt} reviews={reviews} />
    </>
  );
}

function ReviewHistory({ createdAt, reviews }: { createdAt: string | null; reviews: ThesisReviews }) {
  return (
    <section id="thesis-review" className="scroll-mt-6 border-t border-hairline py-7">
      <h3 className="text-[17px] font-medium tracking-[-0.01em] text-foreground">Review history</h3>
      <div className="mt-4 flex items-baseline gap-3.5">
        <span className="h-[7px] w-[7px] shrink-0 rounded-full bg-link" />
        <span className="w-24 shrink-0 text-[13px] text-soft">{createdAt ?? "—"}</span>
        <span className="text-sm text-[#DCDDD8]">Thesis created</span>
      </div>
      {[...reviews.reviews].reverse().map((review) => (
        <div key={review.id} className="mt-4 flex items-baseline gap-3.5">
          <span className={`h-[7px] w-[7px] shrink-0 rounded-full ${verdictDot(review.verdict)}`} />
          <span className="w-24 shrink-0 text-[13px] text-soft">{formatShortDate(review.createdAt) ?? "—"}</span>
          <div className="min-w-0 flex-1">
            <span className="text-sm text-[#DCDDD8]">{verdictLabel(review.verdict)}</span>
            {review.note ? <p className="mt-1 text-[13.5px] leading-relaxed text-dim">{review.note}</p> : null}
          </div>
        </div>
      ))}
      <div className="mt-[18px] flex flex-col gap-3 rounded-xl bg-card px-5 py-[18px]">
        {reviews.reviews.length === 0 ? (
          <p className="text-[13.5px] leading-relaxed text-dim">Review your thesis over time to check whether your original assumptions still hold.</p>
        ) : null}
        <div className="flex flex-wrap items-center gap-2.5">
          {VERDICT_OPTIONS.map((option) => (
            <button
              key={option.value}
              type="button"
              onClick={() => reviews.setVerdict(option.value)}
              className={`h-8 rounded-[8px] px-3 text-[13px] font-medium ${reviews.verdict === option.value ? "bg-link text-background" : "bg-hairline text-muted hover:text-foreground"}`}
            >
              {option.label}
            </button>
          ))}
        </div>
        <textarea
          rows={2}
          value={reviews.note}
          onChange={(event) => reviews.setNote(event.target.value)}
          placeholder="What did you check? Anything that changed?"
          maxLength={2000}
          className="min-w-0 resize-none rounded-[10px] bg-[#0E1013] px-4 py-3 text-[14px] leading-relaxed text-foreground outline-none placeholder:text-faint"
        />
        <div className="flex flex-wrap items-center gap-3">
          <button
            type="button"
            disabled={reviews.adding}
            onClick={reviews.submit}
            className="inline-flex h-9 items-center rounded-[9px] bg-[rgba(91,106,203,0.16)] px-4 text-[13.5px] font-semibold text-[#C3CBF0] hover:bg-[rgba(91,106,203,0.24)] hover:text-foreground disabled:opacity-60"
          >
            {reviews.adding ? "Saving…" : "Log this review"}
          </button>
          {reviews.error ? <span className="text-[12.5px] text-[#B88A74]">{reviews.error}</span> : null}
        </div>
      </div>
    </section>
  );
}

/** Insights attached to the saved thesis, with a link back to where each came from. */
export function EvidencePanel({ points, insights, symbol }: { points: Point[]; insights: Insight[]; symbol: string }) {
  return (
    <div className="rounded-[14px] bg-card px-[18px] pt-[18px] pb-2">
      <div className="flex items-baseline justify-between gap-2.5">
        <span className="text-[13.5px] font-semibold text-foreground">Evidence</span>
        <span className="text-xs text-subtle">{points.length} attached</span>
      </div>
      <p className="mt-1 text-xs text-subtle">Insights you chose to support this thesis</p>
      {points.length === 0 ? (
        <p className="mt-3 border-t border-hairline py-3 text-[13px] leading-relaxed text-dim">None yet. Edit the thesis and add a figure from the filings.</p>
      ) : (
        points.map((point) => {
          const area = insights.find((item) => item.id === point.source)?.area ?? "Research";
          const href = area === "Growth" || area === "Profitability" ? instrumentFinancialsPath(symbol) : instrumentResearchPath(symbol);
          return (
            <div key={point.id} className="border-t border-hairline py-3">
              <p className="text-[13.5px] leading-snug text-[#C9CBC6]">“{point.text}”</p>
              <div className="mt-2 flex flex-wrap items-center gap-2 text-[11.5px]">
                <span className="rounded-[5px] bg-hairline px-1.5 py-0.5 text-muted">{area}</span>
                <Link href={href} className="text-subtle hover:text-link-hover">
                  Source: {area === "Research" ? "Research" : "Financials"}
                </Link>
              </div>
            </div>
          );
        })
      )}
    </div>
  );
}

function SourceMark({ label }: { label: string }) {
  return (
    <span className="inline-flex shrink-0 items-center gap-1.5 text-[11.5px] whitespace-nowrap text-subtle">
      <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden>
        <path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1" />
        <path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1" />
      </svg>
      {label}
    </span>
  );
}
