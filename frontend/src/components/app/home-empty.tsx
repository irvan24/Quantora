"use client";

import { Settings } from "lucide-react";
import Link from "next/link";
import { DashboardWatchlist } from "@/components/app/dashboard-watchlist";
import { MarketSnapshot } from "@/components/app/market-snapshot";
import { ResearchWorkspaceCard } from "@/components/app/research-workspace-card";
import { ThesisHealth } from "@/components/app/thesis-health";
import { type AuthUser, displayName } from "@/lib/auth";
import { homeModel, type HomeModel } from "@/lib/home";
import { getLesson, lessonPath, readCompletedLessons } from "@/lib/learn";
import { getOnboarding } from "@/lib/onboarding";
import { useApiQuery } from "@/lib/use-api-query";

export function HomeDashboard({ user }: { user: AuthUser }) {
  const home = useApiQuery(
    "home",
    async (signal) => ({ model: homeModel(await getOnboarding(signal)) }),
    "Could not load your plan.",
  );
  const model: HomeModel | null = home.data?.model ?? null;
  const error = home.error;
  const loading = home.loading;

  const today = new Intl.DateTimeFormat("en-GB", {
    weekday: "long",
    day: "numeric",
    month: "long",
  }).format(new Date());

  return (
    <div className="mx-auto flex w-full max-w-[1420px] flex-col gap-5 px-4 py-8 sm:px-10 sm:py-[38px]">
      <div className="flex flex-col gap-[22px]">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
          <h1 className="text-[34px] font-light leading-[1.15] tracking-[-0.02em] text-foreground">
            Welcome, {displayName(user)}
          </h1>
          <span className="rounded-full bg-card px-3 py-1 text-xs font-medium text-secondary">
            {today}
          </span>
        </div>

        {error ? <p className="text-[13px] text-danger-text">{error}</p> : null}

        <section aria-labelledby="investment-plan-heading" className="rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
          <div className="flex items-center justify-between gap-3">
            <h2 id="investment-plan-heading" className="text-[17px] font-semibold text-foreground">
              Your investment plan
            </h2>
            <Link
              href="/plan"
              aria-label="View plan"
              className="grid size-8 shrink-0 place-items-center rounded-lg text-muted hover:bg-surface-hover hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
            >
              <Settings aria-hidden="true" className="size-4" />
            </Link>
          </div>
          <dl className="mt-4 grid divide-y divide-foreground/5 sm:grid-cols-3 sm:divide-x sm:divide-y-0">
            <PlanMetric
              label="Plan status"
              value={model?.plan?.value}
              meta={model?.plan?.written}
              loading={loading}
            />
            <PlanMetric
              label="Monthly contribution"
              value={model?.contribution?.value}
              meta={model?.contribution?.value ? model.plan?.written ?? model.contribution.meta : undefined}
              loading={loading}
            />
            <PlanMetric
              label="Time horizon"
              value={model?.horizon ?? undefined}
              meta={model?.horizon ? model.plan?.written : undefined}
              loading={loading}
            />
          </dl>
        </section>
      </div>

      <div className="grid gap-5 lg:grid-cols-[minmax(0,1.22fr)_minmax(0,1fr)]">
        <ContinueExploring lessons={model?.lessons} loading={loading} />

        <ThesisHealth userId={user.id} />

        <ResearchWorkspaceCard userId={user.id} />

        <MarketSnapshot />

        <DashboardWatchlist userId={user.id} />
      </div>
    </div>
  );
}

function ContinueExploring({ lessons, loading }: { lessons?: HomeModel["lessons"]; loading: boolean }) {
  const recommendations = (lessons ?? []).flatMap(({ topic }) => {
    const lesson = getLesson(topic);
    return lesson ? [lesson] : [];
  });
  const completed = readCompletedLessons();
  const completedCount = recommendations.filter(({ topic }) => completed.has(topic)).length;
  const nextLesson = recommendations.find(({ topic }) => !completed.has(topic));

  return (
    <section aria-labelledby="continue-exploring-heading" className="min-h-56 rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
      <h2 id="continue-exploring-heading" className="text-[17px] font-medium text-foreground">Continue exploring</h2>
      <div className="mt-5 grid grid-cols-[7rem_minmax(0,1fr)] items-center gap-3 sm:gap-5" aria-busy={loading}>
        <div aria-hidden="true" className="size-28 rounded-lg bg-app-background" />
        {loading ? (
          <div className="min-w-0">
            <p role="status" className="sr-only">Loading lessons…</p>
            <div aria-hidden="true" className="space-y-2.5 motion-safe:animate-pulse">
              <div className="h-2.5 w-24 max-w-full rounded-full bg-foreground/8" />
              <div className="h-4 w-44 max-w-full rounded-full bg-foreground/8" />
              <div className="h-2.5 w-28 max-w-full rounded-full bg-foreground/8" />
            </div>
          </div>
        ) : (
          <div className="min-w-0">
            <p className="text-xs font-medium text-muted">Learn · Foundations</p>
            <h3 className="mt-1 text-[17px] font-semibold leading-snug text-foreground [overflow-wrap:anywhere]">
              {nextLesson?.title ?? (completedCount > 0 ? "Recommended lessons complete" : "Explore the lesson catalog")}
            </h3>
            {completedCount > 0 && <ExplorationProgress completed={completedCount} total={recommendations.length} />}
            <Link
              href={nextLesson ? lessonPath(nextLesson.topic) : "/learn"}
              className="group mt-2 inline-flex min-h-6 max-w-full items-center gap-1.5 rounded-sm text-xs font-semibold text-chart-accent! transition-colors hover:text-foreground! focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-outline-accent [overflow-wrap:anywhere] motion-reduce:transition-none"
            >
              <span className="underline-offset-4 group-hover:underline">
                {completed.size > 0 ? "Continue learning" : "Start learning"}
              </span>
            </Link>
          </div>
        )}
      </div>
    </section>
  );
}

/*
 * Determinate Progress track adapted from BoardUI.
 * MIT License
 * Copyright (c) 2026 Mertcan Dundar Esmergul (BoardUI)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
function ExplorationProgress({ completed, total }: { completed: number; total: number }) {
  const percentage = (completed / total) * 100;
  const formattedPercentage = `${Math.round(percentage)}%`;

  return (
    <div className="mt-2 max-w-56">
      <div className="mb-1.5 flex flex-wrap items-baseline justify-between gap-x-2 text-[11px] leading-tight text-muted">
        <span id="continue-exploring-progress-label">{completed} of {total} lessons complete</span>
        <span aria-hidden="true" className="tabular-nums">{formattedPercentage}</span>
      </div>
      <div
        role="progressbar"
        aria-labelledby="continue-exploring-progress-label"
        aria-valuemin={0}
        aria-valuemax={total}
        aria-valuenow={completed}
        aria-valuetext={formattedPercentage}
        className="relative h-1 w-full overflow-hidden rounded-full bg-track"
      >
        <span
          aria-hidden="true"
          className="absolute inset-0 origin-left rounded-full bg-chart-accent transition-transform duration-500 ease-[cubic-bezier(0.22,1,0.36,1)] motion-reduce:transition-none"
          style={{ transform: `scaleX(${percentage / 100})` }}
        />
      </div>
    </div>
  );
}

function PlanMetric({ label, value, meta, loading }: {
  label: string;
  value?: string;
  meta?: string;
  loading: boolean;
}) {
  return (
    <div className="flex min-w-0 flex-col py-3 sm:px-6 sm:first:pl-0 sm:last:pr-0 xl:px-12" aria-busy={loading}>
      <dt className="text-[13px] text-muted">{label}</dt>
      {loading ? (
        <dd className="mt-2 h-6 w-24 animate-pulse rounded bg-edge" />
      ) : (
        <dd className="mt-2 flex flex-1 flex-col items-start">
          <span className={`text-xl leading-tight tracking-tight sm:text-[22px] ${value ? "text-foreground" : "text-muted"}`}>
            {value ?? "Not set yet"}
          </span>
          {meta ? <p className="mt-auto pt-6 text-[11px] text-dim">{meta}</p> : null}
        </dd>
      )}
    </div>
  );
}
