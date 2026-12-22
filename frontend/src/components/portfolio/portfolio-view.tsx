"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { ArrowRight, Pencil } from "lucide-react";
import { CompanyMark } from "@/components/company/company-identity";
import { HoldingDialog, type DialogMode } from "@/components/portfolio/holding-dialog";
import { PerformanceSection } from "@/components/portfolio/performance-section";
import { ErrorState } from "@/components/ui/error-state";
import { SectionTitle } from "@/components/ui/section-title";
import { formatDateTime } from "@/lib/format";
import { instrumentPath, instrumentThesisPath } from "@/lib/instruments";
import {
  formatMoney,
  formatShares,
  formatSignedMoney,
  formatSignedRatio,
  formatWeight,
  getPortfolio,
  holdingName,
  signColor,
  type Holding,
  type PortfolioSummary,
  type ThesisStatus,
} from "@/lib/portfolio";
import { useApiQuery } from "@/lib/use-api-query";

const ALLOCATION_COLORS = ["var(--sapio-link)", "var(--sapio-chart-step-2)", "var(--sapio-chart-step-3)", "var(--sapio-chart-step-4)", "var(--sapio-chart-step-5)"];

const THESIS_LABEL: Record<ThesisStatus | "NONE", { label: string; text: string; dot: string | null }> = {
  ACTIVE: { label: "Active", text: "var(--sapio-link-hover)", dot: "var(--sapio-link)" },
  DRAFT: { label: "Draft", text: "var(--sapio-secondary)", dot: "var(--sapio-soft)" },
  NEEDS_REVIEW: { label: "Needs review", text: "var(--sapio-warning)", dot: "var(--sapio-warning)" },
  NONE: { label: "No thesis", text: "var(--sapio-subtle)", dot: null },
};

const TABLE_COLUMNS = "grid-cols-[minmax(190px,2fr)_76px_96px_104px_110px_80px_70px_minmax(200px,1.7fr)_36px]";

export function PortfolioView() {
  const query = useApiQuery("portfolio", (signal) => getPortfolio(signal), "Could not load your portfolio.");
  const portfolio = query.data ?? null;
  const error = query.error;
  const [version, setVersion] = useState(0);
  const [dialog, setDialog] = useState<DialogMode | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  useEffect(() => {
    if (!toast) {
      return;
    }
    const timer = window.setTimeout(() => setToast(null), 4000);
    return () => window.clearTimeout(timer);
  }, [toast]);

  const closeDialog = useCallback(() => setDialog(null), []);
  const { reload } = query;
  const onSaved = useCallback(
    (message: string) => {
      setDialog(null);
      setToast(message);
      reload();
      setVersion((n) => n + 1);
    },
    [reload],
  );

  const ownedSymbols = useMemo(
    () => new Set((portfolio?.holdings ?? []).map((holding) => holding.symbol.toUpperCase())),
    [portfolio],
  );

  if (query.loading) {
    return <PortfolioSkeleton />;
  }

  if (error && !portfolio) {
    return <ErrorState title="Could not load your portfolio" message={error} onRetry={reload} />;
  }

  const holdings = portfolio?.holdings ?? [];
  const hasHoldings = holdings.length > 0;

  return (
    <div className="mx-auto flex w-full max-w-[1120px] flex-col px-4 pb-16 pt-6 tabular-nums sm:px-10">
      <div className="flex flex-wrap items-end justify-between gap-5 pb-8 pt-5">
        <div>
          <h1 className="text-[30px] font-normal tracking-[-0.02em] text-foreground">Portfolio</h1>
          <p className="mt-2 max-w-[560px] text-[14.5px] text-dim">
            Track the companies you own and keep your investment decisions connected to your research.
          </p>
        </div>
        {hasHoldings ? (
          <button
            type="button"
            onClick={() => setDialog({ kind: "add" })}
            className="flex h-[42px] items-center gap-2 rounded-[10px] bg-link px-[18px] text-[14px] font-semibold text-on-link hover:bg-link-hover"
          >
            <span className="-mt-px text-[17px] font-medium">+</span> Add holding
          </button>
        ) : null}
      </div>

      {error ? (
        <p className="mb-6 rounded-xl border border-danger-edge bg-danger-surface px-4 py-2.5 text-[13px] text-danger-text">
          Could not refresh your portfolio: {error}
        </p>
      ) : null}

      {hasHoldings && portfolio ? (
        <div className="flex flex-col gap-12">
          <SummaryStrip summary={portfolio.summary} />
          <AllocationSection holdings={holdings} summary={portfolio.summary} />
          <HoldingsTable holdings={holdings} onEdit={(holding) => setDialog({ kind: "edit", holding })} />
          <StructureSection holdings={holdings} />
          <PerformanceSection version={version} />
        </div>
      ) : (
        <EmptyState onAdd={() => setDialog({ kind: "add" })} />
      )}

      <p className="mt-14 text-[12.5px] text-faint">Quantora shows what you own and why. Decisions remain yours.</p>

      {dialog ? (
        <HoldingDialog
          key={dialog.kind === "edit" ? `edit-${dialog.holding.id}` : "add"}
          mode={dialog}
          ownedSymbols={ownedSymbols}
          onClose={closeDialog}
          onSaved={onSaved}
        />
      ) : null}

      {toast ? (
        <div
          role="status"
          className="fixed bottom-7 left-1/2 z-[60] -translate-x-1/2 rounded-[11px] border border-edge bg-hairline px-4 py-[11px] text-[13.5px] text-foreground shadow-[0_16px_40px_rgba(0,0,0,0.5)] sapio-light:shadow-sm"
        >
          {toast}
        </div>
      ) : null}
    </div>
  );
}

function SummaryStrip({ summary }: { summary: PortfolioSummary }) {
  const unpriced = summary.holdingsCount - summary.pricedCount;
  const asOf = formatDateTime(summary.asOf, { year: false });

  return (
    <section className="flex flex-col gap-3 border-y border-hairline px-0.5 py-5">
      {summary.mixedCurrencies ? (
        <p className="text-[14px] leading-relaxed text-muted">
          Your holdings use more than one currency. Quantora doesn’t convert currencies, so portfolio totals aren’t combined. Each holding shows its own value below.
        </p>
      ) : summary.marketValue == null ? (
        <p className="text-[14px] leading-relaxed text-muted">Current prices are unavailable right now, so portfolio totals can’t be shown.</p>
      ) : (
        <div className="flex flex-wrap items-end gap-x-12 gap-y-4">
          <div className="flex flex-col gap-1.5">
            <span className="text-[12.5px] text-dim">Portfolio value</span>
            <span className="text-[34px] font-light leading-none tracking-[-0.02em] text-foreground">
              {formatMoney(summary.marketValue, summary.currency, 0)}
            </span>
          </div>
          <div className="hidden h-9 w-px bg-tooltip sm:block" />
          <Figure
            label="Unrealized gain"
            value={joinParts(formatSignedMoney(summary.totalReturn, summary.currency, 0), formatSignedRatio(summary.totalReturnPercent))}
            color={signColor(summary.totalReturn)}
          />
          <Figure
            label="Today"
            value={joinParts(formatSignedMoney(summary.dayChange, summary.currency, 0), formatSignedRatio(summary.dayChangePercent, 2))}
            color={signColor(summary.dayChange)}
          />
        </div>
      )}
      <div className="flex flex-wrap gap-x-4 gap-y-1 text-[12px] text-faint">
        <span>{asOf ? `Prices retrieved ${asOf} · may be delayed` : "Prices may be delayed"}</span>
        <span>Gains are price only, against the cost you entered: dividends and fees aren’t included.</span>
        {unpriced > 0 && !summary.mixedCurrencies ? (
          <span>
            {unpriced} {unpriced === 1 ? "holding has" : "holdings have"} no current price and {unpriced === 1 ? "is" : "are"} left out of these totals.
          </span>
        ) : null}
      </div>
    </section>
  );
}

function Figure({ label, value, color }: { label: string; value: string | null; color: string }) {
  return (
    <div className="flex flex-col gap-1.5">
      <span className="text-[12.5px] text-dim">{label}</span>
      <span className="text-[18px] font-normal" style={{ color: value ? color : "var(--sapio-faint)" }}>
        {value ?? "Not available"}
      </span>
    </div>
  );
}

function AllocationSection({ holdings, summary }: { holdings: Holding[]; summary: PortfolioSummary }) {
  const weighted = holdings
    .filter((holding) => holding.weight != null && holding.weight > 0)
    .sort((a, b) => (b.weight ?? 0) - (a.weight ?? 0));

  const slices =
    weighted.length > 5
      ? [
          ...weighted.slice(0, 4).map((holding) => ({ name: holdingName(holding), weight: holding.weight ?? 0 })),
          { name: "Other", weight: weighted.slice(4).reduce((total, holding) => total + (holding.weight ?? 0), 0) },
        ]
      : weighted.map((holding) => ({ name: holdingName(holding), weight: holding.weight ?? 0 }));
  const maxWeight = Math.max(...slices.map((slice) => slice.weight), 0);

  return (
    <section className="flex flex-col gap-4">
      <SectionTitle title="Allocation" hint="Where your money is concentrated" />
      {slices.length === 0 ? (
        <div className="rounded-[14px] bg-card px-7 py-6 text-[13.5px] text-muted">
          {summary.mixedCurrencies
            ? "Weights need a single currency, so allocation isn’t shown for a portfolio that mixes currencies."
            : "Allocation appears once current prices are available for your holdings."}
        </div>
      ) : (
        <div className="flex flex-wrap items-center gap-x-12 gap-y-7 rounded-[14px] bg-card px-5 py-6 sm:px-7">
          <div className="relative mx-auto h-[168px] w-[168px] shrink-0 sm:mx-0">
            <Donut slices={slices} />
            <div className="absolute inset-0 flex flex-col items-center justify-center gap-0.5">
              <span className="text-[22px] font-light text-foreground">{holdings.length}</span>
              <span className="text-[12px] text-soft">{holdings.length === 1 ? "holding" : "holdings"}</span>
            </div>
          </div>
          <div className="flex min-w-[240px] flex-1 flex-col gap-3.5">
            {slices.map((slice, i) => (
              <div key={slice.name + i} className="grid grid-cols-[10px_minmax(0,1fr)_minmax(60px,2fr)_56px] items-center gap-3.5">
                <span className="h-2.5 w-2.5 rounded-[3px]" style={{ background: ALLOCATION_COLORS[Math.min(i, 4)] }} />
                <span className="truncate text-[14px] text-foreground">{slice.name}</span>
                <span className="h-[3px] overflow-hidden rounded-sm bg-surface-hover">
                  <span
                    className="block h-full rounded-sm"
                    style={{ width: `${maxWeight ? (slice.weight / maxWeight) * 100 : 0}%`, background: ALLOCATION_COLORS[Math.min(i, 4)] }}
                  />
                </span>
                <span className="text-right text-[14px] font-medium text-foreground">{formatWeight(slice.weight, 0)}</span>
              </div>
            ))}
            {weighted.length < holdings.length && !summary.mixedCurrencies ? (
              <p className="text-[12px] text-faint">Holdings without a current price aren’t included in these weights.</p>
            ) : null}
          </div>
        </div>
      )}
    </section>
  );
}

function Donut({ slices }: { slices: { name: string; weight: number }[] }) {
  const radius = 70;
  const circumference = 2 * Math.PI * radius;
  const offsets = slices.reduce<number[]>((acc, slice, i) => {
    acc.push(i === 0 ? 0 : acc[i - 1] + slices[i - 1].weight * circumference);
    return acc;
  }, []);
  return (
    <svg width="168" height="168" viewBox="0 0 168 168" className="block" aria-hidden="true">
      <circle cx="84" cy="84" r={radius} fill="none" stroke="var(--sapio-line)" strokeWidth="14" />
      {slices.map((slice, i) => {
        const length = slice.weight * circumference;
        return (
          <circle
            key={slice.name + i}
            cx="84"
            cy="84"
            r={radius}
            fill="none"
            stroke={ALLOCATION_COLORS[Math.min(i, 4)]}
            strokeWidth="14"
            strokeDasharray={`${Math.max(length - (slices.length > 1 ? 2.5 : 0), 0.1)} ${circumference}`}
            strokeDashoffset={-offsets[i]}
            transform="rotate(-90 84 84)"
          />
        );
      })}
    </svg>
  );
}

function HoldingsTable({ holdings, onEdit }: { holdings: Holding[]; onEdit: (holding: Holding) => void }) {
  return (
    <section className="flex flex-col gap-3.5">
      <SectionTitle title="Holdings" hint="What you own, and the reasoning behind it" />
      <div className="overflow-x-auto">
        <div className="flex min-w-[1020px] flex-col">
          <div className={`grid ${TABLE_COLUMNS} items-center gap-4 border-b border-hairline px-3.5 pb-2.5 text-[12px] text-subtle`}>
            <span>Company</span>
            <span className="text-right">Shares</span>
            <span className="text-right">Avg. price</span>
            <span className="text-right">Current price</span>
            <span className="text-right">Market value</span>
            <span className="text-right">Gain</span>
            <span className="text-right">Weight</span>
            <span className="pl-4">Thesis</span>
            <span className="sr-only">Actions</span>
          </div>
          {holdings.map((holding) => (
            <HoldingRow key={holding.id} holding={holding} onEdit={() => onEdit(holding)} />
          ))}
        </div>
      </div>
    </section>
  );
}

function HoldingRow({ holding, onEdit }: { holding: Holding; onEdit: () => void }) {
  const name = holdingName(holding);
  const thesis = THESIS_LABEL[holding.thesis?.status ?? "NONE"];
  const missing = <span className="text-faint" title="Price unavailable">—</span>;

  return (
    <div
      className={`group grid ${TABLE_COLUMNS} items-center gap-4 rounded-[10px] border-b border-line px-3.5 py-[13px] text-[14px] text-foreground transition-colors hover:bg-card`}
    >
      <Link href={instrumentPath(holding.symbol)} className="flex min-w-0 items-center gap-3 text-inherit hover:text-inherit">
        <CompanyMark symbol={holding.symbol} name={name} size={32} />
        <span className="flex min-w-0 flex-col gap-px">
          <span className="truncate text-[14px] font-medium text-foreground">{name}</span>
          <span className="text-[12px] font-semibold tracking-[0.02em] text-subtle">
            {holding.symbol}
            {holding.currency ? <span className="font-normal"> · {holding.currency}</span> : null}
          </span>
        </span>
      </Link>
      <span className="text-right">{formatShares(holding.shares)}</span>
      <span className="text-right text-muted">{formatMoney(holding.averagePrice, holding.currency)}</span>
      <span className="text-right">{holding.price == null ? missing : formatMoney(holding.price, holding.currency)}</span>
      <span className="text-right font-medium text-foreground">
        {holding.marketValue == null ? missing : formatMoney(holding.marketValue, holding.currency, 0)}
      </span>
      <span className="text-right" style={{ color: signColor(holding.totalReturnPercent) }}>
        {formatSignedRatio(holding.totalReturnPercent) ?? missing}
      </span>
      <span className="text-right text-muted">{formatWeight(holding.weight) ?? missing}</span>
      <span className="flex items-center gap-2.5 border-l border-hairline pl-4">
        <span className="inline-flex items-center gap-[7px] whitespace-nowrap text-[13px]" style={{ color: thesis.text }}>
          {thesis.dot ? <span className="h-[5px] w-[5px] shrink-0 rounded-full" style={{ background: thesis.dot }} /> : null}
          {thesis.label}
        </span>
        <Link
          href={instrumentThesisPath(holding.symbol)}
          className="ml-auto flex h-7 items-center gap-1.5 whitespace-nowrap rounded-[7px] px-2.5 text-[13px] font-semibold text-link-hover hover:bg-hairline hover:text-foreground"
        >
          {holding.thesis ? "View thesis" : "Build thesis"}
          <ArrowRight size={11} strokeWidth={2.2} />
        </Link>
      </span>
      <button
        type="button"
        onClick={onEdit}
        aria-label={`Edit ${name}`}
        className="flex h-8 w-8 items-center justify-center rounded-lg text-subtle opacity-60 hover:bg-hairline hover:text-foreground group-hover:opacity-100 focus-visible:opacity-100"
      >
        <Pencil size={13} strokeWidth={1.8} />
      </button>
    </div>
  );
}

function StructureSection({ holdings }: { holdings: Holding[] }) {
  const weighted = holdings.filter((holding) => holding.weight != null).sort((a, b) => (b.weight ?? 0) - (a.weight ?? 0));
  const withThesis = holdings.filter((holding) => holding.thesis);
  const withoutThesis = holdings.filter((holding) => !holding.thesis);
  const needingReview = holdings.filter((holding) => holding.thesis?.status === "NEEDS_REVIEW");
  const facts: { label: string; value: string; note: string; warn?: boolean }[] = [];

  if (weighted.length > 0) {
    const lead = weighted[0];
    const topCount = Math.min(3, weighted.length);
    const top = weighted.slice(0, topCount).reduce((total, holding) => total + (holding.weight ?? 0), 0);
    facts.push({
      label: "Largest position",
      value: `${holdingName(lead)} · ${formatWeight(lead.weight)}`,
      note: `${holdingName(lead)} accounts for ${formatWeight(lead.weight, 0)} of your priced portfolio value.`,
    });
    if (weighted.length > topCount) {
      facts.push({
        label: `Top ${topCount} concentration`,
        value: formatWeight(top) ?? "—",
        note: `Your top ${topCount} positions represent ${formatWeight(top, 0)} of your priced portfolio value.`,
      });
    }
  }
  facts.push({
    label: "Holdings with a thesis",
    value: `${withThesis.length} / ${holdings.length}`,
    note: withoutThesis.length
      ? `${listNames(withoutThesis)} ${withoutThesis.length > 1 ? "have" : "has"} no thesis yet.`
      : "Every holding has a written thesis.",
  });
  facts.push({
    label: "Theses needing review",
    value: String(needingReview.length),
    note: needingReview.length
      ? `${listNames(needingReview)} · not confirmed as still valid in the last 90 days.`
      : "No thesis is waiting for review.",
    warn: needingReview.length > 0,
  });

  return (
    <section className="flex flex-col gap-4">
      <SectionTitle title="Portfolio structure" hint="Observations, not judgments" />
      <div className="grid grid-cols-[repeat(auto-fit,minmax(200px,1fr))] gap-2.5">
        {facts.map((fact) => (
          <div key={fact.label} className="flex flex-col rounded-[14px] border border-hairline p-[18px]">
            <span className="text-[12.5px] text-dim">{fact.label}</span>
            <span className="mt-2 truncate text-[20px] font-normal tracking-[-0.01em]" style={{ color: fact.warn ? "var(--sapio-warning)" : "var(--foreground)" }}>
              {fact.value}
            </span>
            <span className="mt-2.5 text-[12.5px] leading-normal text-soft">{fact.note}</span>
          </div>
        ))}
      </div>
    </section>
  );
}

function EmptyState({ onAdd }: { onAdd: () => void }) {
  return (
    <div className="flex flex-col items-center gap-16 border-t border-hairline pb-2 pt-12">
      <div className="flex max-w-[520px] flex-col items-center pt-6 text-center">
        <svg width="112" height="112" viewBox="0 0 112 112" fill="none" aria-hidden="true">
          {["var(--sapio-link)", "var(--sapio-surface-strong)", "var(--sapio-surface-strong)", "var(--sapio-surface-hover)", "var(--sapio-line)"].map((stroke, i) => (
            <circle
              key={stroke}
              cx="56"
              cy="56"
              r="44"
              stroke={stroke}
              strokeWidth="7"
              strokeDasharray="49.3 227.2"
              strokeDashoffset={-55.3 * i}
              transform="rotate(-90 56 56)"
            />
          ))}
          <path d="M56 49v14M49 56h14" stroke="var(--sapio-faint)" strokeWidth="1.6" strokeLinecap="round" />
        </svg>
        <h2 className="mt-7 text-[30px] font-light tracking-[-0.02em] text-foreground">Build your portfolio</h2>
        <p className="mt-3 text-[15px] leading-relaxed text-dim">
          Add the companies you own to connect your investments with your research and theses.
        </p>
        <div className="mt-7 flex flex-wrap items-center justify-center gap-x-5 gap-y-2">
          <button
            type="button"
            onClick={onAdd}
            className="flex h-11 items-center rounded-[10px] bg-link px-5 text-[14px] font-semibold text-on-link hover:bg-link-hover"
          >
            Add your first holding
          </button>
          <Link href="/research" className="flex h-11 items-center gap-1.5 px-2 text-[14px] font-semibold text-link-hover hover:text-foreground">
            Research a company
            <ArrowRight size={12} strokeWidth={2.2} />
          </Link>
        </div>
      </div>

      <div className="grid w-full max-w-[820px] grid-cols-[repeat(auto-fit,minmax(200px,1fr))] gap-8 border-t border-hairline pt-7">
        <Benefit title="Track what you own" body="Keep your holdings and investment context in one place." />
        <Benefit title="Connect your thesis" body="Remember why you invested and which assumptions matter." />
        <Benefit title="Review over time" body="Revisit your reasoning as the company and its fundamentals evolve." />
      </div>
    </div>
  );
}

function Benefit({ title, body }: { title: string; body: string }) {
  return (
    <div className="flex flex-col gap-1.5">
      <span className="text-[14px] font-semibold text-foreground">{title}</span>
      <span className="text-[13px] leading-relaxed text-soft">{body}</span>
    </div>
  );
}

function PortfolioSkeleton() {
  return (
    <div className="mx-auto flex w-full max-w-[1120px] animate-pulse flex-col gap-12 px-4 pb-16 pt-11 sm:px-10" aria-busy="true" aria-live="polite">
      <div className="flex flex-col gap-3">
        <div className="h-8 w-40 rounded-md bg-card" />
        <div className="h-4 w-[420px] max-w-full rounded bg-card" />
      </div>
      <div className="flex flex-wrap gap-12 border-y border-hairline py-5">
        <div className="h-[52px] w-44 rounded-md bg-card" />
        <div className="h-[52px] w-32 rounded-md bg-card" />
        <div className="h-[52px] w-32 rounded-md bg-card" />
      </div>
      <div className="h-[220px] rounded-[14px] bg-card" />
      <div className="flex flex-col gap-2">
        {Array.from({ length: 4 }).map((_, i) => (
          <div key={i} className="h-[58px] rounded-[10px] bg-card" />
        ))}
      </div>
    </div>
  );
}

function joinParts(...parts: (string | null)[]) {
  const present = parts.filter(Boolean);
  return present.length ? present.join(" · ") : null;
}

function listNames(holdings: Holding[]) {
  const names = holdings.map(holdingName);
  if (names.length <= 3) {
    return names.join(", ");
  }
  return `${names.slice(0, 3).join(", ")} and ${names.length - 3} more`;
}
