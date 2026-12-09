"use client";

import type { FormEvent } from "react";
import Link from "next/link";
import { ArrowUpRight, X } from "lucide-react";
import { instrumentResearchPath } from "@/lib/instruments";
import { SECTION_LABELS, sectionsDone, type Insight, type Point } from "@/components/company/thesis/thesis-model";
import type { ThesisEditor } from "@/components/company/thesis/use-thesis-editor";

/** The thesis form: five sections, progress, and the save actions. */
export function ThesisEditorForm({ editor, displayName }: { editor: ThesisEditor; displayName: string }) {
  const { state } = editor;
  const { fields, status, dirty, thesisId, saving, savedAt, note, error } = state;
  const done = sectionsDone(fields);
  const doneCount = done.filter(Boolean).length;
  const missing = done.map((ready, index) => (ready ? null : SECTION_LABELS[index])).filter((item): item is string => item != null);
  const savedClean = status === "saved" && !dirty;
  const statusLabel = savedClean ? "Saved" : status === "draft" && !dirty ? "Draft" : thesisId && dirty ? "Edited" : "Not saved";

  return (
    <>
      <div className="flex flex-wrap items-end gap-x-6 gap-y-4 pb-6">
        <div className="min-w-0 flex-[1_1_320px]">
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-[28px] font-normal tracking-[-0.02em] text-foreground">Your thesis</h2>
            <span className={`rounded-md px-2 py-0.5 text-[11.5px] font-semibold ${savedClean ? "bg-[rgba(91,106,203,0.14)] text-link-hover" : "bg-hairline text-soft"}`}>
              {statusLabel}
            </span>
          </div>
          <p className="mt-2 max-w-[540px] text-[14.5px] leading-relaxed text-dim">
            Define what you believe about {displayName}, why you believe it, and what would prove you wrong.
          </p>
        </div>
        <div className="flex flex-col items-end gap-2">
          <span className="text-[12.5px] text-soft">
            Thesis progress · <span className="font-semibold text-secondary">{doneCount} / 5</span>
          </span>
          <div className="flex gap-1">
            {done.map((ready, index) => (
              <span key={SECTION_LABELS[index]} className={`h-[3px] w-[22px] rounded-sm ${ready ? "bg-link" : "bg-edge"}`} />
            ))}
          </div>
        </div>
      </div>

      <Section index="01" kicker="My view" title={`What is your overall view of ${displayName}?`} hint="Summarize your investment idea in a few sentences.">
        <textarea
          value={fields.view}
          onChange={(event) => editor.setView(event.target.value)}
          placeholder={`${displayName} is interesting because…`}
          maxLength={4000}
          className="mt-4 block min-h-[132px] w-full resize-y rounded-xl border border-hairline bg-card px-[18px] py-4 text-[15.5px] leading-relaxed text-foreground outline-none placeholder:text-faint focus:border-[#2A3040] focus:bg-[#121418]"
        />
        <p className="mt-2 text-xs text-faint">This is the summary shown on your theses list.</p>
      </Section>

      <Section index="02" kicker="Why this company?" title="What makes this company interesting to you?">
        <PointList
          points={fields.why}
          placeholder="Describe a reason in one line"
          onChange={(id, text) => editor.updatePoint("why", id, text)}
          onRemove={(id) => editor.removePoint("why", id)}
        />
        <AddButton label="Add point" onClick={() => editor.addPoint("why")} />
      </Section>

      <Section index="03" kicker="Growth drivers" title="What could drive the company forward?">
        <div className="mt-4 grid grid-cols-[repeat(auto-fill,minmax(210px,1fr))] gap-2">
          {fields.drivers.map((point) => (
            <div key={point.id} className="flex min-h-16 items-start gap-2.5 rounded-[10px] bg-card px-3.5 py-3">
              <ArrowUpRight size={12} className="mt-1 shrink-0 text-link" strokeWidth={2.2} />
              <textarea
                rows={2}
                value={point.text}
                placeholder="A growth driver"
                onChange={(event) => editor.updatePoint("drivers", point.id, event.target.value)}
                className="min-w-0 flex-1 resize-none bg-transparent text-sm leading-snug text-[#DCDDD8] outline-none placeholder:text-faint"
              />
              <RemoveButton onClick={() => editor.removePoint("drivers", point.id)} />
            </div>
          ))}
          <button
            type="button"
            onClick={() => editor.addPoint("drivers")}
            className="flex min-h-16 items-center justify-center gap-1.5 rounded-[10px] border border-dashed border-edge text-[13px] font-medium text-soft hover:border-[#2A3040] hover:text-foreground"
          >
            + Add growth driver
          </button>
        </div>
      </Section>

      <Section index="04" kicker="Risks" title="What could challenge your thesis?">
        <PointList
          points={fields.risks}
          tone="risk"
          placeholder="Describe a risk in one line"
          onChange={(id, text) => editor.updatePoint("risks", id, text)}
          onRemove={(id) => editor.removePoint("risks", id)}
        />
        <AddButton label="Add risk" onClick={() => editor.addPoint("risks")} />
      </Section>

      <section className="mt-1 rounded-2xl border border-[#1E2330] bg-card px-6 py-[22px]">
        <div className="flex gap-3.5">
          <span className="w-5 shrink-0 text-xs font-semibold text-link">05</span>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="text-[11px] font-semibold tracking-[0.14em] text-link uppercase">What would change my mind?</span>
              <span className="text-[11.5px] text-subtle">the most important part of a thesis</span>
            </div>
            <h3 className="mt-2 text-[19px] font-medium tracking-[-0.01em] text-foreground">What would make your thesis no longer valid?</h3>
            <p className="mt-1 text-[13.5px] text-dim">Name a signal you could actually check later.</p>
            <div className="mt-[18px] flex flex-col gap-2">
              {fields.conds.map((point) => (
                <div key={point.id} className="flex items-start gap-3 rounded-[10px] bg-[#0E1013] px-4 py-3">
                  <span className="mt-0.5 text-xs font-semibold text-link">If</span>
                  <textarea
                    rows={2}
                    value={point.text}
                    placeholder="A sustained slowdown you would not explain away."
                    onChange={(event) => editor.updatePoint("conds", point.id, event.target.value)}
                    className="min-w-0 flex-1 resize-none bg-transparent text-[14.5px] leading-relaxed text-foreground outline-none placeholder:text-faint"
                  />
                  <RemoveButton onClick={() => editor.removePoint("conds", point.id)} />
                </div>
              ))}
            </div>
            <div className="mt-2.5 flex flex-wrap items-center gap-x-4 gap-y-2">
              <button type="button" onClick={() => editor.addPoint("conds")} className="h-[30px] rounded-lg px-2.5 text-[13px] font-medium text-link-hover hover:bg-hairline hover:text-foreground">
                + Add condition
              </button>
              <span className="text-xs text-subtle">Specific signals are easier to revisit than a feeling.</span>
            </div>
          </div>
        </div>
      </section>

      <div className="mt-9 flex flex-col gap-4 border-t border-hairline pt-7">
        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            disabled={saving || savedClean}
            onClick={() => editor.persist("saved")}
            className="inline-flex h-11 items-center rounded-[10px] bg-link px-5 text-sm font-semibold text-background hover:bg-link-hover disabled:opacity-60"
          >
            {saving ? "Saving…" : savedClean ? "Saved" : "Save thesis"}
          </button>
          <button
            type="button"
            disabled={saving}
            onClick={() => editor.persist("draft")}
            className="h-11 rounded-[10px] border border-edge px-[18px] text-sm font-medium text-secondary hover:bg-[#14171B] hover:text-foreground disabled:opacity-60"
          >
            Save as draft
          </button>
          <span className="text-[12.5px] text-soft">
            {error
              ? error
              : note
                ? note
                : savedClean && savedAt
                  ? `Saved · ${savedAt}`
                  : status === "draft" && !dirty && savedAt
                    ? `Draft saved · ${savedAt}`
                    : missing.length
                      ? `Still open: ${missing.join(", ")}`
                      : "Ready to save"}
          </span>
        </div>
        <p className="max-w-[560px] text-[13px] leading-relaxed text-subtle">
          You can come back and change this as the company changes. Quantora keeps the latest version of your reasoning.
        </p>
      </div>
    </>
  );
}

/** Figures from the filings that can be added to the thesis while editing. */
export function FilingsPanel({
  insights,
  attachedSources,
  symbol,
  displayName,
  onAdd,
}: {
  insights: Insight[];
  attachedSources: Set<string>;
  symbol: string;
  displayName: string;
  onAdd: (insight: Insight) => void;
}) {
  return (
    <div className="rounded-[14px] bg-card px-[18px] pt-[18px] pb-2">
      <div className="flex items-baseline justify-between gap-2.5">
        <span className="text-[13.5px] font-semibold text-foreground">From the filings</span>
        <Link href={instrumentResearchPath(symbol)} className="text-xs text-soft hover:text-link-hover">
          Open
        </Link>
      </div>
      <p className="mt-1 text-xs text-subtle">Add a figure to your thesis</p>
      {insights.length === 0 ? (
        <p className="mt-3 border-t border-hairline py-3 text-[13px] leading-relaxed text-dim">
          Research {displayName} first. Insights appear once the filings are loaded.
        </p>
      ) : (
        <div className="mt-2.5">
          {insights.map((insight) => {
            const added = attachedSources.has(insight.id);
            return (
              <div key={insight.id} className="border-t border-hairline py-3">
                <p className="text-[13.5px] leading-snug text-[#C9CBC6]">{insight.text}</p>
                <div className="mt-2 flex items-center justify-between gap-2">
                  <span className="text-[11.5px] text-faint">{insight.area}</span>
                  <button
                    type="button"
                    onClick={() => onAdd(insight)}
                    className={`h-[26px] rounded-[7px] px-2 text-xs font-medium ${added ? "bg-[rgba(91,106,203,0.12)] text-link-hover" : "bg-hairline text-muted hover:text-foreground"}`}
                  >
                    {added ? "Added" : "Add to thesis"}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}

function Section({
  index,
  kicker,
  title,
  hint,
  children,
}: {
  index: string;
  kicker: string;
  title: string;
  hint?: string;
  children: React.ReactNode;
}) {
  return (
    <section className="border-t border-hairline py-7">
      <div className="flex gap-3.5">
        <span className="w-5 shrink-0 text-xs font-semibold text-faint">{index}</span>
        <div className="min-w-0 flex-1">
          <div className="text-[11px] font-semibold tracking-[0.14em] text-subtle uppercase">{kicker}</div>
          <h3 className="mt-2 text-[19px] font-medium tracking-[-0.01em] text-foreground">{title}</h3>
          {hint ? <p className="mt-1 text-[13.5px] text-dim">{hint}</p> : null}
          {children}
        </div>
      </div>
    </section>
  );
}

function PointList({
  points,
  placeholder,
  tone = "plain",
  onChange,
  onRemove,
}: {
  points: Point[];
  placeholder: string;
  tone?: "plain" | "risk";
  onChange: (id: string, text: string) => void;
  onRemove: (id: string) => void;
}) {
  return (
    <div className="mt-4 flex flex-col gap-1.5">
      {points.map((point) => (
        <div key={point.id} className={`flex items-start gap-3 rounded-[10px] px-4 py-2.5 ${tone === "risk" ? "bg-[rgba(194,162,122,0.05)]" : "bg-card"}`}>
          <span className={`mt-2.5 shrink-0 ${tone === "risk" ? "mt-3 h-0.5 w-2 rounded-sm bg-[#B89A74]" : "h-[5px] w-[5px] rounded-full bg-dim"}`} />
          <textarea
            rows={1}
            value={point.text}
            placeholder={placeholder}
            onInput={grow}
            onChange={(event) => onChange(point.id, event.target.value)}
            className="min-w-0 flex-1 resize-none bg-transparent text-[14.5px] leading-relaxed text-[#DCDDD8] outline-none placeholder:text-faint"
          />
          {point.source ? <span className="mt-0.5 shrink-0 rounded-[5px] bg-hairline px-1.5 py-0.5 text-[11px] whitespace-nowrap text-soft">From filings</span> : null}
          <RemoveButton onClick={() => onRemove(point.id)} />
        </div>
      ))}
    </div>
  );
}

function AddButton({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} className="mt-2.5 h-[30px] rounded-lg px-2.5 text-[13px] font-medium text-dim hover:bg-[#141719] hover:text-foreground">
      + {label}
    </button>
  );
}

function RemoveButton({ onClick }: { onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} aria-label="Remove" className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-[#484D55] hover:bg-[#1A1D22] hover:text-secondary">
      <X size={11} strokeWidth={2.2} />
    </button>
  );
}

function grow(event: FormEvent<HTMLTextAreaElement>) {
  const field = event.currentTarget;
  field.style.height = "auto";
  field.style.height = `${field.scrollHeight}px`;
}
