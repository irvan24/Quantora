"use client";

import { CartesianGrid, Dot, Line, LineChart, XAxis, YAxis } from "recharts";
import { ChartContainer, ChartTooltip } from "@/components/ui/chart";
import type { EconomyFrequency, EconomyObservation } from "@/lib/economy";
import { chartPeriods, formatEconomyPeriod, formatEconomyValue, observationStatus } from "./economy-series";

const config = { value: { color: "var(--sapio-link)" } };

export function EconomyChart({ periods, frequency, unit, label, compact = false }: {
  periods: ReturnType<typeof chartPeriods>;
  frequency: EconomyFrequency;
  unit: EconomyObservation["unit"];
  label: string;
  compact?: boolean;
}) {
  const gap = periods.some(({ value }) => value === null);
  return (
    <ChartContainer
      config={config}
      className={compact ? "h-12 w-full min-w-0" : "h-[245px] w-full min-w-0 sm:h-[310px]"}
      initialDimension={compact ? { width: 220, height: 48 } : { width: 320, height: 245 }}
      aria-hidden={compact || undefined}
    >
      <LineChart
        data={periods}
        title={`${label} history${gap ? ", with gaps for unavailable periods" : ""}`}
        accessibilityLayer={!compact}
        margin={compact ? { top: 5, right: 3, bottom: 5, left: 3 } : { top: 9, right: 12, bottom: 3, left: 0 }}
      >
        {!compact && <CartesianGrid vertical={false} stroke="var(--sapio-edge)" strokeDasharray="3 4" />}
        <XAxis dataKey="period" hide={compact} axisLine={false} tickLine={false} minTickGap={32}
          tickFormatter={(date: string) => formatEconomyPeriod(date, frequency)} />
        <YAxis hide={compact} width={62} axisLine={false} tickLine={false} tickCount={5}
          domain={["auto", "auto"]} tickFormatter={(value: number) => `${value}%`} />
        {!compact && (
          <ChartTooltip
            filterNull={false}
            isAnimationActive={false}
            content={({ active, label: period, payload }) => {
              if (!active || typeof period !== "string") return null;
              const point = payload?.[0]?.payload as (typeof periods)[number] | undefined;
              return (
                <div className="rounded-lg bg-surface-raised px-3 py-2 text-xs">
                  <p className="font-semibold">{formatEconomyPeriod(period, frequency)}</p>
                  <p className="mt-1 text-muted">{point?.value == null ? "No observation" : formatEconomyValue(point.value, unit, true)}</p>
                  {point?.status && observationStatus[point.status] && <p className="text-muted">{observationStatus[point.status]}</p>}
                  {point?.locallyRevised && <p className="text-muted">Revised since an earlier Sapio import</p>}
                </div>
              );
            }}
          />
        )}
        <Line dataKey="value" type="linear" stroke="var(--color-value)" strokeWidth={compact ? 1.5 : 2}
          connectNulls={false}
          dot={(dot) => {
            const index = dot.index;
            if (index == null || periods[index]?.value == null) return <g />;
            const isolated = periods[index - 1]?.value == null && periods[index + 1]?.value == null;
            if (frequency !== "ANNUAL" && !isolated) return <g />;
            return <Dot cx={dot.cx} cy={dot.cy} r={compact ? 2 : 3} fill="var(--color-value)" stroke="none" />;
          }}
          activeDot={compact ? false : { r: 4 }} isAnimationActive={false} />
      </LineChart>
    </ChartContainer>
  );
}
