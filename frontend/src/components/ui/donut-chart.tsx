"use client";

import { Label, Pie, PieChart } from "recharts";
import {
  ChartContainer,
  ChartTooltip,
  ChartTooltipContent,
  type ChartConfig,
} from "@/components/ui/chart";

type DonutSegment = {
  key: string;
  label: string;
  color: string;
  count: number;
};

export function DonutChart({
  segments,
  totalLabel,
}: {
  segments: readonly DonutSegment[];
  totalLabel: string;
}) {
  const total = segments.reduce((sum, segment) => sum + segment.count, 0);
  const config: ChartConfig = Object.fromEntries(
    segments.map(({ key, label, color }) => [key, { label, color }]),
  );
  const data = segments.filter(({ count }) => count > 0).map(({ key, count }) => ({
    key,
    count,
    fill: `var(--color-${key})`,
  }));

  return (
    <div className="flex flex-wrap items-center justify-center gap-x-5 gap-y-3 font-sans">
      <ChartContainer
        config={config}
        className="aspect-square size-[124px] shrink-0"
        initialDimension={{ width: 124, height: 124 }}
        role="img"
        aria-label={`${total.toLocaleString()} ${totalLabel.toLowerCase()}`}
      >
        <PieChart margin={{ top: 0, right: 0, bottom: 0, left: 0 }}>
          {total > 0 && (
            <ChartTooltip
              cursor={false}
              content={<ChartTooltipContent hideLabel hideIndicator />}
            />
          )}
          <Pie
            data={total > 0 ? data : [{ key: "empty", count: 1, fill: "var(--sapio-edge)" }]}
            dataKey="count"
            nameKey="key"
            innerRadius="76%"
            outerRadius="96%"
            stroke="none"
            isAnimationActive={total > 0 ? "auto" : false}
            animationDuration={450}
          >
            <Label
              content={({ viewBox }) => {
                if (!viewBox || !("cx" in viewBox) || !("cy" in viewBox)) return null;

                return (
                  <text x={viewBox.cx} y={viewBox.cy} textAnchor="middle" dominantBaseline="middle">
                    <tspan x={viewBox.cx} dy="-0.2em" className="fill-foreground text-2xl font-semibold">
                      {total.toLocaleString()}
                    </tspan>
                    <tspan x={viewBox.cx} dy="1.65em" className="fill-muted text-xs">
                      {totalLabel}
                    </tspan>
                  </text>
                );
              }}
            />
          </Pie>
        </PieChart>
      </ChartContainer>
      <ul className="min-w-[7.5rem] flex-1 space-y-2.5 text-[13px]">
        {segments.map(({ key, label, color, count }) => (
          <li key={key} className="flex items-center gap-2.5">
            <span aria-hidden="true" className="size-2 shrink-0 rounded-full" style={{ backgroundColor: color }} />
            <span className="flex-1 text-secondary">{label}</span>
            <span className="font-medium tabular-nums text-foreground">{count.toLocaleString()}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
