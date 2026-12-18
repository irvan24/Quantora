"use client";

import { useState, type ReactNode } from "react";
import { ArrowUpRight, ChevronDown } from "lucide-react";
import { useCompany } from "@/components/company/company-context";
import { ResearchSkeleton } from "@/components/research/research-skeleton";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/auth";
import { useApiQuery } from "@/lib/use-api-query";

const SECTIONS = [
  ["business", "Business Overview", "Item 1"],
  ["segments", "Business Segments", "Item 8"],
  ["risks", "Risk Factors", "Item 1A"],
  ["management", "Management Discussion", "Item 7"],
] as const;

const BATCH_SIZE = 30;
const DATE_FORMAT = new Intl.DateTimeFormat("en", { dateStyle: "medium", timeZone: "UTC" });

type Cell = { text: string; rowspan: number; colspan: number; header: boolean };
type Block = { type: "heading" | "text" | "list" | "ordered-list" | "table"; text: string | null; rows: Cell[][] | null };
type Section = { id: (typeof SECTIONS)[number][0]; blocks: Block[] };
type Filing = { accession: string; reportingPeriod: string | null; filedOn: string; sourceUrl: string };
type Workspace = {
  status: "AVAILABLE" | "PARTIAL" | "NO_SEC_LISTING" | "NO_FILING" | "LINK_ONLY" | "UNAVAILABLE" | "ERROR";
  filing: Filing | null;
  stale: boolean;
  sections: Section[];
};

export function CompanyBusiness() {
  const { symbol } = useCompany();
  const query = useApiQuery(`company-business:${symbol}`, (signal) =>
    api<Workspace>(`/api/instruments/${encodeURIComponent(symbol)}/business`, { signal }),
  );

  if (query.loading) {
    return (
      <div className="grid gap-3" role="status">
        <span className="sr-only">Loading SEC filing</span>
        <ResearchSkeleton className="h-20 w-full" />
        <ResearchSkeleton className="h-14 w-full" />
        <ResearchSkeleton className="h-14 w-full" />
      </div>
    );
  }

  const data = query.data;
  const filing = data?.filing;
  const hasError = query.error || !data || data.status === "ERROR";
  return (
    <div className="grid min-w-0 content-start gap-5">
      {filing ? <FilingSource filing={filing} /> : null}
      {data?.stale ? <p role="status" className="text-sm text-secondary">The latest check failed. Showing the filing details from the previous successful retrieval when available.</p> : null}
      {hasError ? (
        <BusinessNotice message="We couldn’t load the SEC filing.">
          <Button variant="quiet" className="min-h-9 px-3 text-sm" onClick={query.reload} disabled={query.refreshing}>
            {query.refreshing ? "Retrying…" : "Try again"}
          </Button>
        </BusinessNotice>
      ) : null}
      {data?.status === "NO_SEC_LISTING" ? <BusinessNotice message="This ticker doesn’t resolve to a single verified SEC issuer." /> : null}
      {data?.status === "NO_FILING" ? <BusinessNotice message="EDGAR has no annual Form 10-K for this issuer." /> : null}
      {data?.status === "LINK_ONLY" ? <BusinessNotice message="Read this company’s disclosures in the official filing." /> : null}
      {data?.status === "UNAVAILABLE" ? <BusinessNotice message="The sections couldn’t be extracted reliably. Read them in the official filing." /> : null}
      {data?.status === "PARTIAL" ? <p className="text-sm text-secondary">Some sections are only available in the official filing.</p> : null}
      {data?.sections.length ? (
        <div className="grid min-w-0 gap-3">
          {SECTIONS.map(([id, title, item]) => {
            const section = data.sections.find((candidate) => candidate.id === id);
            return section ? (
              <FilingDisclosure key={`${filing?.accession}:${id}`} title={title} item={item} blocks={section.blocks} initiallyOpen={id === "business"} />
            ) : null;
          })}
        </div>
      ) : null}
    </div>
  );
}

function BusinessNotice({ message, children }: { message: string; children?: ReactNode }) {
  return (
    <div role="status" className="flex flex-wrap items-center gap-3 rounded-2xl bg-card px-5 py-5">
      <p className="text-sm text-secondary">{message}</p>
      {children}
    </div>
  );
}

function FilingSource({ filing }: { filing: Filing }) {
  return (
    <section aria-label="Filing source" className="flex flex-wrap items-start justify-between gap-3 rounded-2xl bg-card px-5 py-4">
      <div className="grid gap-1">
        <p className="text-sm font-semibold text-foreground">Company-reported information · SEC Form 10-K</p>
        <p className="text-sm text-secondary">
          {filing.reportingPeriod ? `Period ended ${DATE_FORMAT.format(new Date(filing.reportingPeriod))} · ` : ""}
          Filed {DATE_FORMAT.format(new Date(filing.filedOn))}
        </p>
        <p className="text-xs text-muted">Accession {filing.accession}</p>
      </div>
      <a href={filing.sourceUrl} target="_blank" rel="noopener noreferrer"
        className="inline-flex items-center gap-1.5 rounded text-sm font-semibold text-link transition-colors hover:text-foreground focus-visible:outline-2 focus-visible:outline-offset-4">
        Official filing <ArrowUpRight size={15} aria-hidden />
        <span className="sr-only"> (opens in a new tab)</span>
      </a>
    </section>
  );
}

function FilingDisclosure({ title, item, blocks, initiallyOpen }: {
  title: string; item: string; blocks: Block[]; initiallyOpen: boolean;
}) {
  const [open, setOpen] = useState(initiallyOpen);
  const [count, setCount] = useState(initiallyOpen ? 4 : BATCH_SIZE);
  const content: ReactNode[] = [];
  if (open) {
    for (let i = 0; i < Math.min(count, blocks.length); i++) {
      const block = blocks[i];
      if (block.type === "list" || block.type === "ordered-list") {
        const List = block.type === "ordered-list" ? "ol" : "ul";
        const start = i;
        const items: ReactNode[] = [];
        while (i < Math.min(count, blocks.length) && blocks[i].type === block.type) {
          items.push(<li key={i}>{blocks[i].text?.replace(/^[•●▪]\s*/, "")}</li>);
          i++;
        }
        i--;
        content.push(<List key={start} className={List === "ol" ? "list-decimal space-y-2 pl-5" : "list-disc space-y-2 pl-5"}>{items}</List>);
      } else if (block.type === "table" && block.rows) {
        content.push(<FilingTable key={i} rows={block.rows} label={`${title}, filing table`} />);
      } else if (block.type === "heading") {
        content.push(<h3 key={i} className="break-words pt-2 text-base font-semibold text-foreground">{block.text}</h3>);
      } else {
        content.push(<p key={i} className="break-words">{block.text}</p>);
      }
    }
  }

  return (
    <details open={open} onToggle={(event) => setOpen(event.currentTarget.open)} className="group min-w-0 rounded-2xl bg-card">
      <summary className="flex cursor-pointer list-none items-center justify-between gap-3 rounded-2xl px-5 py-4 transition-colors hover:bg-surface-hover focus-visible:outline-2 focus-visible:outline-offset-2 [&::-webkit-details-marker]:hidden">
        <span className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
          <span className="font-semibold text-foreground">{title}</span>
          <span className="text-xs text-secondary">{item}</span>
        </span>
        <ChevronDown size={16} aria-hidden className="shrink-0 text-muted group-open:rotate-180 motion-safe:transition-transform" />
      </summary>
      {open ? (
        <div className="grid min-w-0 gap-3 px-5 pt-1 pb-5 text-sm leading-relaxed text-secondary">
          {content}
          {count < blocks.length ? (
            <div className="pt-1">
              <Button variant="quiet" className="min-h-9 px-3 text-sm" onClick={() => setCount((current) => current + BATCH_SIZE)}>Show more from {item}</Button>
            </div>
          ) : null}
        </div>
      ) : null}
    </details>
  );
}

function FilingTable({ rows, label }: { rows: Cell[][]; label: string }) {
  return (
    <div className="max-w-full overflow-x-auto rounded-lg bg-surface-raised focus-visible:outline-2" role="region" aria-label={label} tabIndex={0}>
      <table className="w-full border-collapse text-left text-xs tabular-nums">
        <tbody>
          {rows.map((row, i) => <tr key={i}>
            {row.map((cell, j) => {
              const Tag = cell.header ? "th" : "td";
              return (
                <Tag key={j} rowSpan={cell.rowspan} colSpan={cell.colspan} className="px-2 py-1.5 align-top">
                  {cell.text}
                </Tag>
              );
            })}
          </tr>)}
        </tbody>
      </table>
    </div>
  );
}
