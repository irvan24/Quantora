"use client";

import { useMemo } from "react";
import { useCompany } from "@/components/company/company-context";
import { CompanyContentSkeleton } from "@/components/company/company-skeleton";
import { EvidencePanel, SavedThesis } from "@/components/company/thesis/saved-thesis";
import { FilingsPanel, ThesisEditorForm } from "@/components/company/thesis/thesis-editor";
import {
  buildInsights,
  captureSnapshot,
  displayName as companyDisplayName,
  kept,
  parseDraft,
  serializeDraft,
  watchingNow,
  type ThesisFields,
} from "@/components/company/thesis/thesis-model";
import { useThesisEditor, type LoadedThesis } from "@/components/company/thesis/use-thesis-editor";
import { useThesisReviews } from "@/components/company/thesis/use-thesis-reviews";
import { getCompanyStatements, type CompanyProfile, type StatementLine } from "@/lib/instruments";
import { findThesisForSymbol, getThesisDraft, listThesisReviews, saveThesisDraft, type ThesisReview } from "@/lib/theses";
import { useApiQuery } from "@/lib/use-api-query";

type ThesisData = LoadedThesis & { reviews: ThesisReview[] };

export function CompanyThesis() {
  const company = useCompany();
  const statements = useApiQuery(`statements:${company.symbol}:ANNUAL`, (signal) =>
    getCompanyStatements(company.symbol, "ANNUAL", signal).catch(() => null),
  );
  const thesis = useApiQuery(`thesis:${company.symbol}`, (signal) => loadThesis(company.symbol, signal), "Could not load your thesis.");

  if (thesis.loading || statements.loading) {
    return <CompanyContentSkeleton />;
  }
  if (!thesis.data) {
    return <p className="text-[15px] text-dim">{thesis.error ?? "Could not load your thesis."}</p>;
  }

  // Keyed so the editor state is built once from what was loaded, never patched afterwards.
  return (
    <ThesisWorkspace
      key={`${company.symbol}:${thesis.data.thesis?.id ?? "new"}`}
      company={company}
      lines={statements.data?.lines ?? []}
      data={thesis.data}
    />
  );
}

function ThesisWorkspace({ company, lines, data }: { company: CompanyProfile; lines: StatementLine[]; data: ThesisData }) {
  const editor = useThesisEditor(company, lines, data);
  const reviews = useThesisReviews(editor.state.thesisId, data.reviews, editor.markReviewed);
  const { fields, status, dirty, editing, snapshot, createdAt, needsReview } = editor.state;

  const name = companyDisplayName(company);
  const currency = company.currency ?? "USD";
  const insights = useMemo(() => buildInsights(lines, currency), [lines, currency]);
  const reading = status === "saved" && !dirty && !editing;
  const attached = [...fields.why, ...fields.drivers, ...fields.risks].filter((point) => point.source && point.text.trim());
  const editingSources = new Set([...fields.why, ...fields.risks].map((point) => point.source).filter((id): id is string => Boolean(id)));

  return (
    <div className="flex flex-col gap-8 lg:flex-row lg:items-start">
      <div className="min-w-0 flex-[1_1_420px]">
        {reading ? (
          <SavedThesis
            view={fields.view}
            why={kept(fields.why)}
            drivers={kept(fields.drivers)}
            risks={kept(fields.risks)}
            conditions={kept(fields.conds)}
            createdAt={createdAt}
            needsReview={needsReview}
            snapshot={snapshot ?? captureSnapshot(company, lines)}
            snapshotFrozen={snapshot != null}
            watching={watchingNow(company, lines, currency)}
            insights={insights}
            onEdit={editor.startEditing}
            reviews={reviews}
          />
        ) : (
          <ThesisEditorForm editor={editor} displayName={name} />
        )}
      </div>

      <aside className="flex min-w-0 flex-col gap-3.5 lg:w-[280px] lg:shrink-0">
        {reading ? (
          <EvidencePanel points={attached} insights={insights} symbol={company.symbol} />
        ) : (
          <FilingsPanel
            insights={insights}
            attachedSources={editingSources}
            symbol={company.symbol}
            displayName={name}
            onAdd={editor.addInsight}
          />
        )}
        <p className="px-1.5 text-xs leading-relaxed text-faint">Quantora organises your reasoning. It doesn’t rate the company or recommend a decision.</p>
      </aside>
    </div>
  );
}

async function loadThesis(symbol: string, signal: AbortSignal): Promise<ThesisData> {
  const thesis = await findThesisForSymbol(symbol, signal);
  if (thesis) {
    // Review history is secondary to the thesis itself; show the thesis without it.
    const reviews = await listThesisReviews(thesis.id, signal).catch(() => [] as ThesisReview[]);
    return { thesis, reviews, draft: null };
  }
  return { thesis: null, reviews: [], draft: await loadDraft(symbol, signal) };
}

const LEGACY_DRAFT_KEY = (symbol: string) => `quantora.thesis.${symbol}`;

/**
 * The server draft, after a one-time upload of a draft that older versions kept in this
 * browser only. The browser copy is removed once the server has one.
 */
async function loadDraft(symbol: string, signal: AbortSignal): Promise<ThesisFields | null> {
  const saved = await getThesisDraft(symbol, signal);
  const legacy = readLegacyDraft(symbol);
  if (saved) {
    clearLegacyDraft(symbol);
    return parseDraft(saved.content);
  }
  if (!legacy) {
    return null;
  }
  await saveThesisDraft(symbol, serializeDraft(legacy));
  clearLegacyDraft(symbol);
  return legacy;
}

function readLegacyDraft(symbol: string) {
  try {
    return parseDraft(window.localStorage.getItem(LEGACY_DRAFT_KEY(symbol)));
  } catch {
    return null;
  }
}

function clearLegacyDraft(symbol: string) {
  try {
    window.localStorage.removeItem(LEGACY_DRAFT_KEY(symbol));
  } catch {
    // Storage can be unavailable (private mode); the server copy is what counts.
  }
}
