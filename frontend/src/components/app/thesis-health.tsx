"use client";

import Link from "next/link";
import { Label, PolarAngleAxis, PolarRadiusAxis, RadialBar, RadialBarChart } from "recharts";
import { ChartContainer, ChartTooltip, ChartTooltipContent, type ChartConfig } from "@/components/ui/chart";
import { StatusDot } from "@/components/ui/status-dot";
import { listTheses, THESIS_LOOKUP_SIZE } from "@/lib/theses";
import { useApiQuery } from "@/lib/use-api-query";

const statuses = [
  { key: "ACTIVE", label: "Up to date", color: "var(--sapio-positive)" },
  { key: "NEEDS_REVIEW", label: "Needs review", color: "var(--sapio-warning)" },
  { key: "DRAFT", label: "Draft", color: "var(--sapio-chart-neutral)" },
] as const;

type ThesisCounts = Record<(typeof statuses)[number]["key"], number>;

const chartConfig: ChartConfig = Object.fromEntries(
  statuses.map(({ key, label, color }) => [key, { label, color }]),
);

const cardLink = "group inline-flex min-h-6 w-fit items-center gap-1.5 rounded-sm text-xs font-semibold text-muted! transition-colors hover:text-link-hover! focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-link motion-reduce:transition-none";
const chartLayout = "grid w-full items-center gap-x-4 gap-y-3 @[300px]:grid-cols-[minmax(152px,1fr)_minmax(112px,1fr)]";

/*
 * Radial Chart – Stacked adapted from shadcn/ui.
 * MIT License
 * Copyright (c) 2023 shadcn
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
function ThesisRadialChart({ counts, total }: { counts?: ThesisCounts; total: number }) {
  const hasTheses = counts !== undefined && total > 0;
  const formattedTotal = total.toLocaleString("en-US");

  return (
    <ChartContainer
      config={chartConfig}
      className="mx-auto h-[104px] w-full max-w-[194px] aspect-auto"
      initialDimension={{ width: 152, height: 104 }}
    >
      <RadialBarChart
        accessibilityLayer={Boolean(counts)}
        aria-label={counts ? `${formattedTotal} total theses` : undefined}
        data={[{ ...counts, track: 1 }]}
        startAngle={180}
        endAngle={0}
        cy="92%"
        innerRadius={55}
        outerRadius={73}
        margin={{ top: 0, right: 0, bottom: 0, left: 0 }}
      >
        <PolarAngleAxis type="number" domain={[0, Math.max(total, 1)]} tick={false} axisLine={false} />
        {hasTheses ? (
          statuses.filter(({ key }) => counts[key] > 0).map(({ key, label }) => (
            <RadialBar
              key={key}
              dataKey={key}
              name={label}
              stackId="theses"
              cornerRadius={4}
              fill={`var(--color-${key})`}
              isAnimationActive="auto"
              animationDuration={400}
              animationEasing="ease-out"
            />
          ))
        ) : (
          <RadialBar dataKey="track" cornerRadius={4} fill="var(--sapio-track)" isAnimationActive={false} />
        )}
        {hasTheses && (
          <ChartTooltip cursor={false} content={<ChartTooltipContent hideLabel className="border-0 bg-panel shadow-none" />} />
        )}
        {counts && (
          <PolarRadiusAxis tick={false} tickLine={false} axisLine={false}>
            <Label content={({ viewBox }) => {
              if (!viewBox || !("cx" in viewBox) || !("cy" in viewBox)) return null;
              const { cx, cy = 0 } = viewBox;
              return (
                <text x={cx} y={cy} textAnchor="middle" aria-hidden="true" pointerEvents="none">
                  <tspan x={cx} y={cy - 17} className="fill-foreground text-[26px] font-semibold tabular-nums">
                    {formattedTotal}
                  </tspan>
                  <tspan x={cx} y={cy - 2} className="fill-muted text-[11px]">Total theses</tspan>
                </text>
              );
            }} />
          </PolarRadiusAxis>
        )}
      </RadialBarChart>
    </ChartContainer>
  );
}

async function loadThesisHealth(signal: AbortSignal) {
  const counts: ThesisCounts = { ACTIVE: 0, NEEDS_REVIEW: 0, DRAFT: 0 };
  let page = await listTheses(0, THESIS_LOOKUP_SIZE, signal);

  while (true) {
    // The API supplies effective status, including stale reviews. Archived theses are outside this chart.
    for (const { status } of page.items) {
      if (status !== "ARCHIVED") counts[status] += 1;
    }
    if (!page.hasNext) return counts;
    page = await listTheses(page.page + 1, THESIS_LOOKUP_SIZE, signal);
  }
}

export function ThesisHealth({ userId }: { userId: number }) {
  const { data, error, loading, reload } = useApiQuery(
    `thesis-health:${userId}`,
    loadThesisHealth,
    "Could not load thesis health.",
  );

  const total = data ? statuses.reduce((sum, { key }) => sum + data[key], 0) : 0;

  return (
    <section aria-labelledby="thesis-health-heading" className="@container min-h-56 rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <h2 id="thesis-health-heading" className="text-[17px] font-medium text-foreground">Thesis health</h2>
        <Link href="/theses" className={cardLink}>
          <span className="underline-offset-4 group-hover:underline">View theses</span>
        </Link>
      </div>

      <div className="mt-4 flex min-h-[124px] items-center" aria-busy={loading}>
        {loading ? (
          <div className="w-full">
            <p role="status" className="sr-only">Loading thesis health…</p>
            <div aria-hidden="true" className={`${chartLayout} motion-safe:animate-pulse`}>
              <ThesisRadialChart total={0} />
              <div className="space-y-3">
                <div className="h-2.5 w-24 rounded-full bg-edge" />
                <div className="h-2.5 w-20 rounded-full bg-edge" />
                <div className="h-2.5 w-14 rounded-full bg-edge" />
              </div>
            </div>
          </div>
        ) : error || !data ? (
          <div className="text-sm text-muted">
            <p role="status">Could not load thesis health.</p>
            <button type="button" onClick={reload} className={`${cardLink} mt-1 hover:underline`}>Try again</button>
          </div>
        ) : (
          <div className={chartLayout}>
            <ThesisRadialChart counts={data} total={total} />
            <div>
              <dl className="space-y-2 text-[13px]">
                {statuses.map(({ key, label, color }) => (
                  <div key={key} className="flex items-center justify-between gap-2">
                    <dt className="flex min-w-0 items-center gap-2 text-secondary">
                      <StatusDot color={color} />
                      {label}
                    </dt>
                    <dd className="font-semibold tabular-nums text-foreground">{data[key].toLocaleString("en-US")}</dd>
                  </div>
                ))}
              </dl>
              {total === 0 && (
                <Link href="/theses" className={`${cardLink} mt-2`}>
                  <span className="underline-offset-4 group-hover:underline">Create a thesis</span>
                </Link>
              )}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
