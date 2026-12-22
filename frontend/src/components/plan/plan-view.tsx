"use client";

import Link from "next/link";
import { useId, useState } from "react";
import { CalendarDays, Check, Clock, Euro, Pencil, Plus, Target, User } from "lucide-react";
import { buttonClass } from "@/components/ui/button";
import { StatusDot } from "@/components/ui/status-dot";
import { AnimatedSapioField } from "@/components/visuals/animated-sapio-field";
import { getOnboarding, parsedAmount, type OnboardingAnswers } from "@/lib/onboarding";
import { ALLOCATION_BUCKETS, RULE_EXAMPLES, TONE_COLOR, allocationTotal, planView } from "@/lib/plan";
import { useApiQuery } from "@/lib/use-api-query";
import styles from "./plan-view.module.css";

export function PlanView() {
  const plan = useApiQuery("plan", async (signal) => planView(await getOnboarding(signal)), "Could not load your plan.");
  const view = plan.data ?? null;
  const [showExamples, setShowExamples] = useState(false);
  const examplesId = useId();

  if (plan.error && !view) {
    return <p className="px-6 py-16 text-[13px] text-danger-text sm:px-11">{plan.error}</p>;
  }
  if (!view) {
    return <PlanSkeleton />;
  }

  return (
    <div className="mx-auto flex w-full max-w-[1180px] flex-col gap-[52px] px-4 py-10 sm:px-11 sm:py-[46px]">
      <div className="flex flex-wrap items-start gap-8">
        <div className="min-w-0 flex-[1_1_420px]">
          <h1 className="text-[38px] font-light tracking-[-0.025em] leading-tight text-foreground">My Plan</h1>
        </div>
        <Link
          href="/plan/edit"
          className="mt-1.5 flex h-10 items-center gap-2.5 rounded-[10px] border border-line-strong bg-surface-raised px-[17px] text-[13.5px] font-medium text-foreground hover:bg-surface-hover hover:text-foreground"
        >
          <Pencil size={14} strokeWidth={1.7} aria-hidden="true" />
          Edit plan
        </Link>
      </div>

      <section className="relative isolate overflow-hidden rounded-[20px] bg-editorial px-5 pt-9 pb-8 sm:px-[38px]">
        <div aria-hidden="true" className={styles.strategyIllustration}>
          <AnimatedSapioField />
        </div>
        <div className="relative">
          <h2 className="max-w-[22ch] text-[33px] font-normal tracking-[-0.02em] leading-snug text-foreground">
            {view.goalTitle}
          </h2>
          <p className="mt-3.5 max-w-[46ch] text-[15px] leading-relaxed text-muted">{view.goalBlurb}</p>
          <div className="mt-[38px] grid grid-cols-2 gap-1 overflow-hidden rounded-[13px] lg:grid-cols-4">
            <Metric icon="time" label="Time horizon" value={view.horizon} />
            <Metric icon="money" label="Contribution" value={view.contribution} />
            <Metric icon="user" label="Experience" value={view.experience} />
            <Metric icon="target" label="Approach" value={view.approach} />
          </div>
        </div>
      </section>

      <section>
        <div className="flex flex-wrap items-baseline gap-4 border-b border-line pb-4">
          <h3 className="text-[10.5px] font-semibold tracking-[0.18em] text-dim uppercase">Financial foundation</h3>
          <span className="min-w-0 flex-[1_1_260px] text-[13.5px] text-dim">
            
          </span>
          <Link href="/plan/edit#foundation" className="text-[13px] font-medium text-link hover:text-link-hover">
            Update
          </Link>
        </div>
        <div className="mt-6 flex flex-wrap items-start gap-x-14 gap-y-9">
          <FoundationStat label="Emergency savings" item={view.savings} />
          <FoundationStat label="High-interest debt" item={view.debt} />
          {view.showSavingsLesson ? (
            <Link
              href="/learn"
              className="block min-w-0 flex-[1_1_280px] rounded-xl border border-line bg-card-alt px-[18px] py-4 hover:bg-surface-raised"
            >
              <div className="text-[10px] font-semibold tracking-[0.16em] text-dim uppercase">Worth understanding</div>
              <div className="mt-2 text-[13.5px] leading-relaxed text-foreground">
                Why emergency savings matter before investing.
              </div>
              <div className="mt-2.5 text-[12.5px] font-medium text-link">Learn</div>
            </Link>
          ) : null}
        </div>
      </section>

      <div className="flex flex-wrap items-stretch gap-5">
        <section className={`flex min-w-0 flex-[1_1_440px] flex-col rounded-[18px] px-[30px] pt-7 pb-[26px] ${view.allocation ? "bg-card" : "min-h-[300px] bg-editorial"}`}>
          <h3 className="text-[19px] font-medium tracking-[-0.01em] text-foreground">{view.allocation ? "Your target allocation" : "Target allocation"}</h3>
          {view.allocation && (
            <p className="mt-2.5 max-w-[46ch] text-[13.5px] leading-relaxed text-dim">
              How you want to divide your investments across asset types.
            </p>
          )}
          {view.allocation ? (
            <div className="mt-6 flex flex-col gap-2.5 border-y border-line py-6">
              {ALLOCATION_BUCKETS.map((bucket) => {
                const value = view.allocation?.[bucket.key] ?? 0;
                return (
                  <div key={bucket.key} className="flex flex-wrap items-center gap-4">
                    <div className="min-w-0 flex-[1_1_160px] text-sm text-foreground">{bucket.label}</div>
                    <div className="h-1 min-w-0 flex-[1_1_120px] overflow-hidden rounded-sm bg-edge">
                      <div className="h-full rounded-sm bg-cta" style={{ width: `${Math.min(100, value)}%` }} />
                    </div>
                    <div className="w-12 text-right text-sm font-medium text-foreground">{value}%</div>
                  </div>
                );
              })}
              <div className="pt-2 text-[12.5px] text-dim">Total {allocationTotal(view.allocation)}%</div>
            </div>
          ) : (
            <EmptyPanel
              icon="allocation"
              title="Define your allocation"
              body="Set your own targets across asset classes."
              primary={{ href: "/plan/edit#allocation", label: "Set allocation" }}
              secondary={{ href: "/learn", label: "Learn about allocation" }}
            />
          )}
          {view.allocation && <div className="mt-[18px] text-xs leading-relaxed text-faint">Quantora never sets targets for you. You decide the mix.</div>}
        </section>

        <section className={`flex min-w-0 flex-[1_1_440px] flex-col rounded-[18px] px-[30px] pt-7 pb-[26px] ${view.rules.length > 0 ? "bg-card" : "min-h-[300px] bg-editorial"}`}>
          <div className="flex flex-wrap items-baseline gap-3">
            <h3 className="text-[19px] font-medium tracking-[-0.01em] text-foreground">{view.rules.length > 0 ? "Your rules" : "Investing rules"}</h3>
            {view.rules.length > 0 ? (
              <span className="text-[12.5px] text-dim">
                {view.rules.length} {view.rules.length === 1 ? "rule" : "rules"}
              </span>
            ) : null}
          </div>
          {view.rules.length > 0 && (
            <p className="mt-2.5 max-w-[46ch] text-[13.5px] leading-relaxed text-dim">
              Personal rules keep your decisions consistent over time.
            </p>
          )}
          {view.rules.length > 0 ? (
            <div className="mt-6 flex flex-col">
              {view.rules.map((rule) => (
                <div key={rule} className="flex items-start gap-3 border-t border-line py-3">
                  <Check size={15} strokeWidth={2} color="var(--sapio-positive)" className="mt-0.5 shrink-0" aria-hidden="true" />
                  <span className="text-sm leading-relaxed text-foreground">{rule}</span>
                </div>
              ))}
            </div>
          ) : (
            <>
              <EmptyPanel
                icon="rules"
                title="Create your own rules"
                body="Stay consistent with your investing principles."
                primary={{ href: "/plan/edit#rules", label: "Add a rule" }}
                secondaryAction={{
                  label: showExamples ? "Hide examples" : "See examples",
                  onClick: () => setShowExamples((open) => !open),
                  expanded: showExamples,
                  controls: examplesId,
                }}
              />
              <div id={examplesId} hidden={!showExamples} className="mt-4 rounded-xl bg-app-background px-5 py-4">
                <div className="text-[10px] font-semibold tracking-[0.16em] text-dim uppercase">
                  Examples from other investors
                </div>
                <div className="mt-3.5 flex flex-wrap gap-2">
                  {RULE_EXAMPLES.slice(0, 4).map((example) => (
                    <span key={example} className="rounded-lg bg-surface-hover px-3 py-2 text-[13px] text-secondary">
                      {example}
                    </span>
                  ))}
                </div>
                <div className="mt-3.5 text-xs leading-relaxed text-faint">
                  These are examples, not recommendations. Your rules are yours to write.
                </div>
              </div>
            </>
          )}
        </section>
      </div>

      <div className="flex flex-wrap items-stretch gap-5">
        <ContributionsCard answers={view.answers} />

        <section className="flex min-w-0 flex-[1_1_320px] flex-col rounded-2xl border border-line bg-card-alt px-[26px] pt-6 pb-[22px]">
          <div className="flex flex-wrap items-center gap-3">
            <h3 className="text-[15.5px] font-semibold text-foreground">Plan review</h3>
            {view.upToDate ? (
              <span className="flex items-center gap-1.5 text-[12.5px] text-dim">
                <Check size={13} strokeWidth={2} color="var(--sapio-positive)" aria-hidden="true" />
                Plan up to date
              </span>
            ) : (
              <span className="text-[12.5px] text-dim">Needs a review</span>
            )}
          </div>
          <div className="mt-5 flex flex-wrap gap-6">
            <MiniStat label="Last reviewed" value={view.lastReviewed ?? "Not reviewed yet"} />
            <MiniStat label="Next review" value={view.nextReview} />
          </div>
          <p className="mt-[22px] border-t border-line pt-[18px] text-[13px] leading-relaxed text-dim">
            Your goals can change. Review your plan periodically to make sure it still reflects what you want.
          </p>
          <div className="mt-auto pt-[18px]">
            <TextLink href="/plan/edit#review" muted>
              Review plan early
            </TextLink>
          </div>
        </section>
      </div>

      <div className="text-[12.5px] text-faint">Quantora helps you think. It never tells you what to buy.</div>
    </div>
  );
}

function PlanSkeleton() {
  return (
    <div className="mx-auto flex w-full max-w-[1180px] animate-pulse flex-col gap-[52px] px-4 py-10 sm:px-11 sm:py-[46px]" aria-busy="true" aria-live="polite">
      <div className="flex flex-wrap items-start gap-8">
        <div className="flex min-w-0 flex-[1_1_420px] flex-col gap-3">
          <div className="h-9 w-40 rounded bg-card" />
          <div className="h-5 w-56 rounded bg-card" />
        </div>
        <div className="h-10 w-28 rounded-[10px] bg-card" />
      </div>
      <div className="h-[280px] rounded-[20px] bg-card" />
      <div className="flex flex-col gap-6">
        <div className="h-4 w-48 rounded bg-card" />
        <div className="flex flex-wrap gap-x-14 gap-y-9">
          {Array.from({ length: 2 }).map((_, i) => (
            <div key={i} className="h-16 w-48 rounded bg-card" />
          ))}
        </div>
      </div>
    </div>
  );
}

function Metric({
  label,
  value,
  icon,
}: {
  label: string;
  value: string;
  icon: "time" | "money" | "user" | "target";
}) {
  return (
    <div className="min-w-0 bg-surface-raised/78 px-3 py-[18px] sm:px-5">
      <div className="flex items-center gap-1.5 sm:gap-2">
        <MetricIcon name={icon} />
        <span className="text-[10.5px] font-semibold tracking-[0.14em] text-dim uppercase">{label}</span>
      </div>
      <div className="mt-3 text-[16.5px] font-medium text-foreground">{value}</div>
    </div>
  );
}

function MetricIcon({ name }: { name: "time" | "money" | "user" | "target" }) {
  const props = { size: 14, strokeWidth: 1.7, color: "var(--sapio-dim)", "aria-hidden": true } as const;
  if (name === "time") {
    return <Clock {...props} />;
  }
  if (name === "money") {
    return <Euro {...props} />;
  }
  if (name === "user") {
    return <User {...props} />;
  }
  return <Target {...props} />;
}

function FoundationStat({
  label,
  item,
}: {
  label: string;
  item: { label: string; tone: keyof typeof TONE_COLOR } | null;
}) {
  return (
    <div className="min-w-0 flex-[1_1_200px]">
      <div className="text-[12.5px] text-dim">{label}</div>
      <div className="mt-2.5 flex items-center gap-2.5">
        <StatusDot color={item ? TONE_COLOR[item.tone] : "var(--sapio-faint)"} />
        <span className="text-base font-medium text-foreground">{item?.label ?? "Not set yet"}</span>
      </div>
    </div>
  );
}

function EmptyPanel({
  icon,
  title,
  body,
  primary,
  secondary,
  secondaryAction,
}: {
  icon: "allocation" | "rules";
  title: string;
  body: string;
  primary: { href: string; label: string };
  secondary?: { href: string; label: string };
  secondaryAction?: { label: string; onClick: () => void; expanded: boolean; controls: string };
}) {
  const focus = "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-outline-accent";
  const linkAction = `inline-flex min-h-9 items-center justify-center gap-1.5 rounded-sm px-1 text-[13px] font-semibold text-chart-accent! underline-offset-4 hover:underline ${focus}`;

  return (
    <div className="flex flex-1 flex-col items-center justify-center gap-2 pt-2 text-center">
      <svg viewBox="0 0 88 88" aria-hidden="true" focusable="false" className="size-[88px] shrink-0" fill="none">
        {icon === "allocation" ? (
          <>
            <circle cx="44" cy="44" r="29" stroke="var(--sapio-art-line)" strokeWidth="7" />
            <path d="M37 44h14m-7-7v14" stroke="var(--sapio-chart-accent)" strokeWidth="2" strokeLinecap="round" />
          </>
        ) : (
          <>
            <rect x="21" y="13" width="46" height="62" rx="8" fill="var(--sapio-art-surface)" stroke="var(--sapio-art-line)" strokeWidth="1.5" />
            <path d="M30 33l2.5 2.5 4-5M30 49l2.5 2.5 4-5" stroke="var(--sapio-chart-accent)" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
            <path d="M43 33h14M43 49h14M43 61h9" stroke="var(--sapio-art-detail)" strokeWidth="1.6" strokeLinecap="round" />
          </>
        )}
      </svg>
      <div>
        <h4 className="text-[17px] font-semibold text-foreground">{title}</h4>
        <p className="mt-1 text-[13px] leading-relaxed text-muted">{body}</p>
      </div>
      <div className="mt-2 flex flex-wrap items-center justify-center gap-x-3 gap-y-1">
        <Link href={primary.href} className={buttonClass(
          "primary",
          `inline-flex min-h-9 items-center gap-1.5 bg-primary! px-3 text-[13px] text-on-primary! transition-colors duration-150 hover:bg-primary-hover! motion-reduce:transition-none ${focus}`,
        )}>
          {icon === "rules" && <Plus size={14} aria-hidden="true" />}
          {primary.label}
        </Link>
        {secondary && (
          <Link href={secondary.href} className={linkAction}>
            {secondary.label}
          </Link>
        )}
        {secondaryAction && (
          <button type="button" className={linkAction} onClick={secondaryAction.onClick}
            aria-expanded={secondaryAction.expanded} aria-controls={secondaryAction.controls}>
            {secondaryAction.label}
          </button>
        )}
      </div>
    </div>
  );
}

const monthsPerContributionPeriod = { MONTH: 1, QUARTER: 3, YEAR: 12 };
const contributionCurrency = new Intl.NumberFormat("en-GB", {
  style: "currency",
  currency: "EUR",
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
});
const contributionMonth = new Intl.DateTimeFormat("en-GB", { month: "long", year: "numeric" });

function ContributionsCard({ answers }: { answers: OnboardingAnswers }) {
  const now = new Date();
  const period = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
  const target = parsedAmount(answers);
  const monthlyTarget = target === null ? null : target / monthsPerContributionPeriod[answers.contributionPeriod];

  return (
    <section aria-labelledby="plan-contributions-heading" className="flex min-h-[244px] min-w-0 flex-[1_1_320px] flex-col rounded-2xl bg-editorial px-[26px] pt-6 pb-[22px]">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <h3 id="plan-contributions-heading" className="text-[15.5px] font-semibold text-foreground">Contributions</h3>
        <time dateTime={period} className="inline-flex items-center gap-1.5 text-xs text-muted">
          <CalendarDays size={14} strokeWidth={1.6} aria-hidden="true" />
          {contributionMonth.format(now)}
        </time>
      </div>
      <div className="mt-4">
        <p className="text-xs font-medium text-muted">Monthly target</p>
        <p className={`mt-1 leading-tight tracking-tight ${monthlyTarget === null ? "text-xl font-medium text-muted" : "text-[32px] font-semibold text-foreground tabular-nums"}`}>
          {monthlyTarget === null ? "Not set yet" : contributionCurrency.format(monthlyTarget)}
        </p>
      </div>
      <div aria-hidden="true" className="mt-4 h-1 w-full rounded-full bg-track" />
      <p className="mt-2 text-[13px] text-muted">No contributions recorded yet.</p>
      <div className="mt-auto pt-3">
        <Link href="/portfolio" className={buttonClass(
          "primary",
          "inline-flex min-h-9 items-center gap-1.5 bg-primary! px-3 text-[13px] text-on-primary! transition-colors duration-150 hover:bg-primary-hover! focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-outline-accent motion-reduce:transition-none",
        )}>
          <Plus size={14} aria-hidden="true" /> Record contribution
        </Link>
      </div>
    </section>
  );
}

function MiniStat({ label, value, muted }: { label: string; value: string; muted?: boolean }) {
  return (
    <div className="min-w-0 flex-[1_1_120px]">
      <div className="text-[10.5px] font-semibold tracking-[0.16em] text-dim uppercase">{label}</div>
      <div className={`mt-2.5 text-[19px] tracking-[-0.01em] ${muted ? "text-faint" : "text-foreground"}`}>{value}</div>
    </div>
  );
}

function TextLink({ href, children, muted }: { href: string; children: React.ReactNode; muted?: boolean }) {
  return (
    <Link
      href={href}
      className={`flex items-center gap-2 text-[13px] font-medium ${muted ? "text-dim hover:text-link" : "text-link hover:text-link-hover"}`}
    >
      {children}
    </Link>
  );
}
