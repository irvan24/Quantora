"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { ArrowRight, Check } from "lucide-react";
import { useCompany } from "@/components/company/company-context";
import {
  formatCompactMoney,
  formatPrice,
  getCompanyStatements,
  instrumentThesisPath,
  instrumentValuationPath,
  shortSummary,
  type CompanyProfile,
  type StatementLine,
} from "@/lib/instruments";
import { getResearchProgress, saveResearchProgress, type ResearchArea } from "@/lib/research";
import { useApiQuery } from "@/lib/use-api-query";

type AreaId = "business" | "growth" | "profit" | "health" | "valuation" | "risks";

type Tile = { label: string; value: string };
type Table = { headers: string[]; rows: { label: string; cells: string[] }[] };

type Area = {
  id: AreaId;
  name: string;
  question: string;
  facts: string[];
  further: string;
  tiles: Tile[];
  table: Table | null;
};

const OPEN_QUESTIONS: { text: string; area: AreaId }[] = [
  { text: "Which products or customers actually drive revenue?", area: "business" },
  { text: "Is the latest growth rate repeatable?", area: "growth" },
  { text: "Can current margins hold if the mix of the business changes?", area: "profit" },
  { text: "What would have to stay true for this price to make sense?", area: "valuation" },
];

export function CompanyResearch() {
  const company = useCompany();
  const statements = useApiQuery(
    `statements:${company.symbol}:ANNUAL`,
    (signal) => getCompanyStatements(company.symbol, "ANNUAL", signal),
    "Filings could not be loaded.",
  );
  const lines = useMemo(() => statements.data?.lines ?? [], [statements.data]);
  const filingsNote = statements.error;
  const progress = useApiQuery(`research-progress:${company.symbol}`, (signal) => loadProgress(company.symbol, signal));
  const reviewed = (progress.data ?? []).map(toAreaId);
  const [progressError, setProgressError] = useState<string | null>(null);
  const [area, setArea] = useState<AreaId>("business");

  const currency = company.currency ?? "USD";
  const areas = useMemo(() => buildAreas(company, lines, currency), [company, lines, currency]);
  const selected = areas.find((item) => item.id === area) ?? areas[0];
  const sides = useMemo(() => cases(company, lines, currency), [company, lines, currency]);
  const displayName = company.name.replace(/\s+Inc\.?$/i, "").trim() || company.name;

  async function toggleReviewed(id: AreaId) {
    const before = progress.data ?? [];
    const next = reviewed.includes(id) ? reviewed.filter((item) => item !== id) : [...reviewed, id];
    progress.setData(() => next.map(toResearchArea));
    setProgressError(null);
    try {
      await saveResearchProgress(company.symbol, next.map(toResearchArea));
    } catch (err) {
      progress.setData(() => before);
      setProgressError(err instanceof Error ? err.message : "Could not save your progress.");
    }
  }

  function openArea(id: AreaId) {
    setArea(id);
    document.getElementById("research-workspace")?.scrollIntoView({ behavior: "smooth", block: "start" });
  }

  if (!selected) {
    return null;
  }

  return (
    <>
      <div className="flex flex-wrap items-end gap-x-6 gap-y-3">
        <div className="min-w-0 flex-[1_1_360px]">
          <h2 className="text-[22px] font-normal tracking-[-0.015em] text-foreground">Research {displayName}</h2>
          <p className="mt-1.5 max-w-[58ch] text-sm text-dim">Six questions. Each one uses the filings, then asks what they still don’t answer.</p>
        </div>
        <span className="text-[12.5px] text-soft">
          {reviewed.length} of {areas.length} areas reviewed
        </span>
      </div>

      {filingsNote ? <p className="text-sm text-dim">{filingsNote}</p> : null}
      {progressError ? <p className="text-sm text-danger-text">{progressError}</p> : null}

      <div className="grid grid-cols-[repeat(auto-fit,minmax(170px,1fr))] gap-2.5">
        {areas.map((item) => {
          const active = item.id === selected.id;
          const done = reviewed.includes(item.id);
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setArea(item.id)}
              className={`flex min-h-[122px] flex-col rounded-xl px-4 py-3.5 text-left ${active ? "border border-line-strong bg-surface-selected" : "border border-transparent bg-card hover:bg-line"}`}
            >
              <span className="text-sm font-semibold text-foreground">{item.name}</span>
              <span className="mt-1.5 text-[12.5px] leading-snug text-dim">{item.question}</span>
              <span className="mt-auto flex items-center gap-2.5 pt-3.5">
                <span className="h-[3px] flex-1 overflow-hidden rounded-sm bg-surface-hover">
                  <span className="block h-full bg-link" style={{ width: done ? "100%" : "0%" }} />
                </span>
                <span className="text-[11.5px] text-subtle">{done ? "Reviewed" : "Open"}</span>
              </span>
            </button>
          );
        })}
      </div>

      <section id="research-workspace" className="scroll-mt-6 rounded-2xl bg-card px-5 py-6 sm:px-7">
        <div className="flex flex-wrap items-end gap-4 border-b border-hairline pb-5">
          <div className="min-w-0 flex-1">
            <div className="text-[11px] font-semibold tracking-[0.14em] text-subtle uppercase">Research area</div>
            <h3 className="mt-2 text-xl font-normal tracking-[-0.01em] text-foreground">{selected.name}</h3>
            <p className="mt-1 text-sm text-muted">{selected.question}</p>
          </div>
          <button
            type="button"
            onClick={() => toggleReviewed(selected.id)}
            className={`inline-flex h-7 items-center gap-1.5 rounded-lg px-2.5 text-xs font-medium ${reviewed.includes(selected.id) ? "bg-link/14 text-link-hover" : "border border-edge text-soft hover:text-foreground"}`}
          >
            <Check size={12} strokeWidth={2.4} />
            {reviewed.includes(selected.id) ? "Reviewed" : "Mark as reviewed"}
          </button>
        </div>

        <div className="flex flex-col gap-4 pt-5">
          {selected.tiles.length > 0 ? (
            <div className="grid grid-cols-[repeat(auto-fit,minmax(140px,1fr))] gap-2">
              {selected.tiles.map((tile) => (
                <div key={tile.label} className="rounded-[10px] bg-surface-inset px-3.5 py-3">
                  <div className="text-xs text-soft">{tile.label}</div>
                  <div className="mt-1.5 text-[19px] font-light tracking-[-0.01em] text-foreground">{tile.value}</div>
                </div>
              ))}
            </div>
          ) : null}
          {selected.table ? <EvidenceTable table={selected.table} /> : null}
          {selected.facts.length > 0 ? (
            <ul className="flex flex-col gap-2.5">
              {selected.facts.map((fact) => (
                <li key={fact} className="flex gap-3 text-sm leading-relaxed text-foreground">
                  <span className="mt-2 h-1 w-1 shrink-0 rounded-sm bg-track" />
                  {fact}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-dim">Not enough filed history yet to answer this from the numbers.</p>
          )}
          <p className="text-[13.5px] leading-relaxed text-muted">
            <span className="mr-2 text-xs font-medium text-subtle">Still open</span>
            {selected.further}
          </p>
        </div>
      </section>

      <section className="rounded-2xl bg-card px-5 py-6 sm:px-7">
        <h3 className="text-[15px] font-semibold text-foreground">Challenge the thesis</h3>
        <p className="mt-1 text-[12.5px] text-subtle">The strongest evidence on each side. Not a prediction.</p>
        <div className="mt-5 grid grid-cols-[repeat(auto-fit,minmax(280px,1fr))] gap-4">
          <CaseList title="Bull case" note="Evidence that supports a thesis" mark="+" items={sides.bull} onOpen={openArea} />
          <CaseList title="Bear case" note="Evidence that challenges a thesis" mark="−" items={sides.bear} onOpen={openArea} />
        </div>
      </section>

      <section className="rounded-2xl bg-card px-4 pt-6 pb-2">
        <div className="px-3">
          <h3 className="text-[15px] font-semibold text-foreground">Questions the filings don’t answer</h3>
        </div>
        <div className="mt-3">
          {OPEN_QUESTIONS.map((item) => (
            <button
              key={item.text}
              type="button"
              onClick={() => openArea(item.area)}
              className="flex w-full items-center gap-4 border-t border-hairline px-3 py-3.5 text-left hover:bg-line"
            >
              <span className="min-w-0 flex-1 text-[14.5px] leading-snug text-foreground">{item.text}</span>
              <span className="rounded-md bg-hairline px-2 py-0.5 text-xs text-soft">{areas.find((entry) => entry.id === item.area)?.name}</span>
            </button>
          ))}
        </div>
      </section>

      <section className="flex flex-wrap items-center gap-6 rounded-2xl bg-card px-7 py-6">
        <div className="min-w-0 flex-1">
          <div className="text-[17px] font-medium text-foreground">Ready to write it down?</div>
          <p className="mt-1 text-sm text-dim">A thesis is your reason, plus what would prove you wrong.</p>
          <p className="mt-3 text-[12.5px] text-subtle">
            {reviewed.length > 0 ? `You’ve reviewed ${reviewed.length} of ${areas.length} areas.` : "You can start with any area."}
          </p>
        </div>
        <Link href={instrumentThesisPath(company.symbol)} className="inline-flex h-[42px] items-center gap-2 rounded-[10px] bg-link px-4 text-sm font-semibold text-on-link hover:bg-link-hover">
          Write a thesis
          <ArrowRight size={14} strokeWidth={2.1} />
        </Link>
      </section>

      <div className="flex flex-wrap gap-x-6 gap-y-2 text-[12.5px] text-subtle">
        <span>Quantora organises evidence and questions. It doesn’t rate the company or recommend a decision.</span>
        <span className="ml-auto">
          <Link href={instrumentValuationPath(company.symbol)} className="hover:text-secondary">
            Valuation detail
          </Link>
          {" · "}
          Delayed third-party data · {currency}
        </span>
      </div>
    </>
  );
}

function CaseList({
  title,
  note,
  mark,
  items,
  onOpen,
}: {
  title: string;
  note: string;
  mark: string;
  items: { text: string; area: AreaId }[];
  onOpen: (area: AreaId) => void;
}) {
  return (
    <div className="rounded-xl bg-surface-inset px-5 pt-4 pb-2">
      <div className="text-sm font-semibold text-foreground">{title}</div>
      <div className="mt-0.5 text-[12.5px] text-subtle">{note}</div>
      {items.length === 0 ? <p className="mt-4 border-t border-hairline py-3 text-sm text-dim">Nothing in the filings stands out on this side yet.</p> : null}
      {items.map((item) => (
        <div key={item.text} className="flex items-baseline gap-3 border-t border-hairline py-2.5">
          <span className="w-3 text-[15px] text-dim">{mark}</span>
          <span className="min-w-0 flex-1 text-sm leading-relaxed text-foreground">{item.text}</span>
          <button type="button" onClick={() => onOpen(item.area)} className="text-[11.5px] text-subtle hover:text-link-hover">
            {labelFor(item.area)}
          </button>
        </div>
      ))}
    </div>
  );
}

function EvidenceTable({ table }: { table: Table }) {
  const columns = `minmax(140px,1.6fr) repeat(${table.headers.length}, minmax(72px,1fr))`;
  return (
    <div className="overflow-x-auto">
      <div className="grid border-b border-edge pb-2 text-[11.5px] font-medium text-subtle" style={{ gridTemplateColumns: columns }}>
        <span />
        {table.headers.map((header) => (
          <span key={header} className="text-right">
            {header}
          </span>
        ))}
      </div>
      {table.rows.map((row) => (
        <div key={row.label} className="grid border-b border-line py-2 text-[13.5px]" style={{ gridTemplateColumns: columns }}>
          <span className="text-muted">{row.label}</span>
          {row.cells.map((cell, index) => (
            <span key={`${row.label}-${index}`} className={`text-right ${index === row.cells.length - 1 ? "font-medium text-secondary" : "text-foreground"}`}>
              {cell}
            </span>
          ))}
        </div>
      ))}
    </div>
  );
}

function buildAreas(company: CompanyProfile, lines: StatementLine[], currency: string): Area[] {
  const first = lines[0];
  const last = lines[lines.length - 1];
  const money = (value: number | null | undefined) => formatCompactMoney(value, currency) ?? "—";
  const year = last?.label ?? "the latest year";
  const summary = company.summary ? shortSummary(company.summary, 280) : null;
  const revenueCagr = first && last ? cagr(first.income.revenue, last.income.revenue, Math.max(1, lines.length - 1)) : null;
  const margins = last ? marginSet(last) : null;
  const earlierMargins = first && last && first !== last ? marginSet(first) : null;
  const netCash = last?.balance.cashAndInvestments != null && last.balance.totalDebt != null ? last.balance.cashAndInvestments - last.balance.totalDebt : null;
  const earlierNet = first && first !== last && first.balance.cashAndInvestments != null && first.balance.totalDebt != null ? first.balance.cashAndInvestments - first.balance.totalDebt : null;
  const returned = last ? shareholderCash(last.cashFlow.dividendsPaid, last.cashFlow.shareRepurchases) : null;
  const fcf = last?.cashFlow.freeCashFlow ?? null;
  const pe = company.financials?.peRatio ?? null;

  const growthRows = lines.slice(-5).map((line, index, rows) => {
    const previous = index === 0 ? lines[lines.length - rows.length - 1] : rows[index - 1];
    const change = previous ? growth(line.income.revenue, previous.income.revenue) : null;
    return { label: line.label, cells: [money(line.income.revenue), signed(change)] };
  });

  return [
    {
      id: "business",
      name: "Business",
      question: "How does this company make money?",
      tiles: [
        { label: `Revenue · ${year}`, value: money(last?.income.revenue) },
        { label: "Gross profit", value: money(last?.income.grossProfit) },
        { label: "Employees", value: company.employees ? new Intl.NumberFormat("en-US").format(company.employees) : "—" },
      ].filter((tile) => tile.value !== "—"),
      table: null,
      facts: [
        summary ?? "The company description isn’t available for this listing.",
        "Product and regional mix aren’t in the standard filing feed, so revenue here is the whole company.",
      ],
      further: "Which products, customers or countries would have to keep working for this revenue to hold up?",
    },
    {
      id: "growth",
      name: "Growth",
      question: "Is the business growing, and from what?",
      tiles: revenueCagr != null && first && last ? [{ label: `${lines.length - 1}Y revenue CAGR`, value: signed(revenueCagr) }] : [],
      table: growthRows.length > 1 ? { headers: ["Revenue", "Change"], rows: growthRows } : null,
      facts: [
        revenueCagr != null && first && last
          ? `Revenue grew ${signed(revenueCagr)} a year from ${first.label} to ${last.label}.`
          : "At least two fiscal years are needed before a growth rate means anything.",
      ],
      further: "Was the latest year a one-off, or the pace you should expect from here?",
    },
    {
      id: "profit",
      name: "Profitability",
      question: "How much of revenue becomes profit and cash?",
      tiles: [
        { label: "Free cash flow", value: money(fcf) },
        { label: "FCF / net income", value: ratio(fcf, last?.income.netIncome) },
      ].filter((tile) => tile.value !== "—"),
      table:
        margins && earlierMargins && first
          ? {
              headers: [first.label, last.label, "Change"],
              rows: [
                marginRow("Gross margin", earlierMargins.gross, margins.gross),
                marginRow("Operating margin", earlierMargins.operating, margins.operating),
                marginRow("Net margin", earlierMargins.net, margins.net),
                marginRow("FCF margin", earlierMargins.fcf, margins.fcf),
              ].filter((row) => row.cells[0] !== "—" || row.cells[1] !== "—"),
            }
          : null,
      facts: [
        fcf != null && last?.income.netIncome
          ? `${year} converted ${ratio(fcf, last.income.netIncome)} of net income into free cash flow.`
          : "Cash conversion appears once both net income and free cash flow are filed.",
      ],
      further: "How much of any margin change came from mix, pricing, or costs?",
    },
    {
      id: "health",
      name: "Financial health",
      question: "Can the business fund itself?",
      tiles: [
        { label: "Cash & investments", value: money(last?.balance.cashAndInvestments) },
        { label: "Total debt", value: money(last?.balance.totalDebt) },
        { label: "Net cash", value: netCash == null ? "—" : money(netCash) },
        {
          label: "Current ratio",
          value: ratio(last?.balance.totalCurrentAssets ?? null, last?.balance.totalCurrentLiabilities ?? null, false),
        },
      ].filter((tile) => tile.value !== "—"),
      table:
        earlierNet != null && netCash != null && first
          ? { headers: [first.label, last.label, "Change"], rows: [{ label: "Net cash", cells: [money(earlierNet), money(netCash), money(netCash - earlierNet)] }] }
          : null,
      facts: [
        netCash == null
          ? "Cash and debt aren’t both available for the latest filing."
          : netCash >= 0
            ? `Cash and investments exceed debt by ${money(netCash)}.`
            : `Debt exceeds cash and investments by ${money(Math.abs(netCash))}.`,
        returned != null && fcf != null
          ? returned > fcf
            ? `Dividends and buybacks (${money(returned)}) were larger than free cash flow (${money(fcf)}).`
            : `Free cash flow covered dividends and buybacks, with ${money(fcf - returned)} left over.`
          : "Shareholder payouts appear once dividends, buybacks and free cash flow are filed.",
      ],
      further: "What would capital returns look like if operating cash flow fell?",
    },
    {
      id: "valuation",
      name: "Valuation",
      question: "What is the price asking you to believe?",
      tiles: [
        { label: "Price", value: formatPrice(company.quote?.price, currency) ?? "—" },
        { label: "Market value", value: money(company.quote?.marketCap) },
        { label: "P/E", value: pe != null && pe > 0 ? `${pe.toFixed(1)}x` : "—" },
        {
          label: "Price / FCF",
          value: company.quote?.marketCap != null && fcf != null && fcf > 0 ? `${(company.quote.marketCap / fcf).toFixed(1)}x` : "—",
        },
      ].filter((tile) => tile.value !== "—"),
      table: null,
      facts: [
        pe != null && pe > 0
          ? `Each dollar of trailing earnings currently costs about $${pe.toFixed(0)}.`
          : "A trailing P/E isn’t available, so the price can’t be compared with recent earnings yet.",
        revenueCagr != null ? `Revenue grew ${signed(revenueCagr)} a year over the filed history. The multiple only makes sense next to a growth rate you believe.` : "Pair the multiple with a growth rate you can defend.",
      ],
      further: "What growth rate seems realistic for the next decade, and what multiple would you still pay if it slowed?",
    },
    {
      id: "risks",
      name: "Risks",
      question: "What could weaken the thesis?",
      tiles: [],
      table: null,
      facts: riskFacts({ returned, fcf, netCash, earlierNet, pe, lines, year, money }),
      further: "Which of these would change your mind, and which are you willing to live with?",
    },
  ];
}

function cases(company: CompanyProfile, lines: StatementLine[], currency: string) {
  const first = lines[0];
  const last = lines[lines.length - 1];
  const money = (value: number | null | undefined) => formatCompactMoney(value, currency) ?? "—";
  const bull: { text: string; area: AreaId }[] = [];
  const bear: { text: string; area: AreaId }[] = [];
  const revenueCagr = first && last ? cagr(first.income.revenue, last.income.revenue, Math.max(1, lines.length - 1)) : null;
  if (last?.cashFlow.freeCashFlow != null && last.cashFlow.freeCashFlow > 0) {
    bull.push({ text: `Free cash flow was ${money(last.cashFlow.freeCashFlow)} in ${last.label}.`, area: "profit" });
  }
  if (revenueCagr != null && revenueCagr > 0 && first && last) {
    bull.push({ text: `Revenue grew ${signed(revenueCagr)} a year from ${first.label} to ${last.label}.`, area: "growth" });
  }
  const startMargin = first ? marginSet(first).gross : null;
  const endMargin = last ? marginSet(last).gross : null;
  if (startMargin != null && endMargin != null && endMargin - startMargin >= 2 && first && last) {
    bull.push({ text: `Gross margin widened from ${startMargin.toFixed(1)}% to ${endMargin.toFixed(1)}%.`, area: "profit" });
  }
  const netCash = last && last.balance.cashAndInvestments != null && last.balance.totalDebt != null ? last.balance.cashAndInvestments - last.balance.totalDebt : null;
  if (netCash != null && netCash > 0) {
    bull.push({ text: `Cash and investments exceed debt by ${money(netCash)}.`, area: "health" });
  }
  const returned = last ? shareholderCash(last.cashFlow.dividendsPaid, last.cashFlow.shareRepurchases) : null;
  const fcf = last?.cashFlow.freeCashFlow ?? null;
  if (fcf != null && returned != null && returned > fcf) {
    bear.push({ text: `Dividends and buybacks exceeded free cash flow in ${last?.label}.`, area: "health" });
  }
  if (lines.length >= 3) {
    const latest = growth(lines[lines.length - 1].income.revenue, lines[lines.length - 2].income.revenue);
    const prior = growth(lines[lines.length - 2].income.revenue, lines[lines.length - 3].income.revenue);
    if (latest != null && prior != null && latest + 2 < prior) {
      bear.push({ text: `The latest revenue change (${signed(latest)}) was slower than the year before (${signed(prior)}).`, area: "growth" });
    }
  }
  const pe = company.financials?.peRatio;
  if (pe != null && pe >= 30) {
    bear.push({ text: `The trailing P/E is ${pe.toFixed(1)}x, so more of the outcome depends on earnings that are not here yet.`, area: "valuation" });
  }
  const earlierNet = first && first !== last && first.balance.cashAndInvestments != null && first.balance.totalDebt != null ? first.balance.cashAndInvestments - first.balance.totalDebt : null;
  if (earlierNet != null && netCash != null && netCash < earlierNet) {
    bear.push({ text: `Net cash fell from ${money(earlierNet)} to ${money(netCash)}.`, area: "health" });
  }
  return { bull: bull.slice(0, 3), bear: bear.slice(0, 3) };
}

function riskFacts(input: {
  returned: number | null;
  fcf: number | null;
  netCash: number | null;
  earlierNet: number | null;
  pe: number | null;
  lines: StatementLine[];
  year: string;
  money: (value: number | null | undefined) => string;
}) {
  const facts: string[] = [];
  if (input.returned != null && input.fcf != null && input.returned > input.fcf) {
    facts.push(`In ${input.year}, cash returned to shareholders was larger than free cash flow.`);
  }
  if (input.earlierNet != null && input.netCash != null && input.netCash < input.earlierNet) {
    facts.push(`Net cash declined from ${input.money(input.earlierNet)} to ${input.money(input.netCash)} over the filed years.`);
  }
  if (input.pe != null && input.pe >= 30) {
    facts.push(`A ${input.pe.toFixed(1)}x trailing P/E leaves less room if growth disappoints.`);
  }
  if (input.lines.length >= 3) {
    const latest = growth(input.lines[input.lines.length - 1].income.revenue, input.lines[input.lines.length - 2].income.revenue);
    if (latest != null && latest < 0) {
      facts.push(`Revenue fell ${signed(latest)} in the latest year.`);
    }
  }
  if (facts.length === 0) {
    facts.push("The filings don’t show a single stress point by themselves. Concentration, competition and regulation still sit outside this feed.");
  }
  return facts;
}

function marginSet(line: StatementLine) {
  return {
    gross: percentOf(line.income.grossProfit, line.income.revenue),
    operating: percentOf(line.income.operatingIncome, line.income.revenue),
    net: percentOf(line.income.netIncome, line.income.revenue),
    fcf: percentOf(line.cashFlow.freeCashFlow, line.income.revenue),
  };
}

function marginRow(label: string, earlier: number | null, latest: number | null) {
  const delta = earlier != null && latest != null ? latest - earlier : null;
  const deltaText = delta == null ? "—" : `${delta > 0 ? "+" : delta < 0 ? "−" : ""}${Math.abs(delta).toFixed(1)} pts`;
  return { label, cells: [percent(earlier), percent(latest), deltaText] };
}

function labelFor(area: AreaId) {
  return { business: "Business", growth: "Growth", profit: "Profitability", health: "Health", valuation: "Valuation", risks: "Risks" }[area];
}

const LEGACY_PROGRESS_KEY = (symbol: string) => `quantora.research.${symbol}`;

/**
 * Server progress, after a one-time upload of what older versions kept in this browser only.
 * The browser copy is removed once the server has it.
 */
async function loadProgress(symbol: string, signal: AbortSignal): Promise<ResearchArea[]> {
  const saved = await getResearchProgress(symbol, signal);
  const legacy = readLegacyProgress(symbol);
  if (saved.reviewedAreas.length > 0 || legacy.length === 0) {
    clearLegacyProgress(symbol);
    return saved.reviewedAreas;
  }
  const migrated = await saveResearchProgress(symbol, legacy);
  clearLegacyProgress(symbol);
  return migrated.reviewedAreas;
}

function readLegacyProgress(symbol: string): ResearchArea[] {
  try {
    const raw = window.localStorage.getItem(LEGACY_PROGRESS_KEY(symbol));
    const parsed = raw ? (JSON.parse(raw) as unknown) : [];
    return Array.isArray(parsed) ? parsed.filter(isAreaId).map(toResearchArea) : [];
  } catch {
    return [];
  }
}

function clearLegacyProgress(symbol: string) {
  try {
    window.localStorage.removeItem(LEGACY_PROGRESS_KEY(symbol));
  } catch {
    // Storage can be unavailable (private mode); the server copy is what counts.
  }
}

const AREA_IDS: AreaId[] = ["business", "growth", "profit", "health", "valuation", "risks"];

function isAreaId(value: unknown): value is AreaId {
  return typeof value === "string" && (AREA_IDS as string[]).includes(value);
}

function toResearchArea(id: AreaId): ResearchArea {
  return id.toUpperCase() as ResearchArea;
}

function toAreaId(area: ResearchArea): AreaId {
  return area.toLowerCase() as AreaId;
}


function percentOf(numer: number | null | undefined, denom: number | null | undefined) {
  if (numer == null || denom == null || denom === 0) {
    return null;
  }
  return (numer / denom) * 100;
}

function percent(value: number | null) {
  return value == null ? "—" : `${value.toFixed(1)}%`;
}

function growth(current: number | null | undefined, previous: number | null | undefined) {
  if (current == null || previous == null || previous === 0) {
    return null;
  }
  return ((current - previous) / Math.abs(previous)) * 100;
}

function cagr(first: number | null | undefined, last: number | null | undefined, years: number) {
  if (first == null || last == null || first <= 0 || last <= 0 || years <= 0) {
    return null;
  }
  return (Math.pow(last / first, 1 / years) - 1) * 100;
}

function signed(value: number | null) {
  if (value == null || !Number.isFinite(value)) {
    return "—";
  }
  const sign = value > 0 ? "+" : value < 0 ? "−" : "";
  return `${sign}${Math.abs(value).toFixed(1)}%`;
}

function ratio(numer: number | null | undefined, denom: number | null | undefined, asPercent = true) {
  if (numer == null || denom == null || denom === 0) {
    return "—";
  }
  const value = numer / denom;
  return asPercent ? `${(value * 100).toFixed(0)}%` : value.toFixed(2);
}

function abs(value: number | null | undefined) {
  return value == null ? null : Math.abs(value);
}

function shareholderCash(dividends: number | null | undefined, buybacks: number | null | undefined) {
  const paid = abs(dividends);
  const repurchased = abs(buybacks);
  if (paid == null || repurchased == null) {
    return null;
  }
  return paid + repurchased;
}
