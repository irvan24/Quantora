"use client";

import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import { ResearchSkeleton } from "@/components/research/research-skeleton";
import { countryPath, economyAvailability } from "@/lib/economy";
import { useEconomyDirectory } from "./economy-directory";
import { countryGeography } from "./economy-content";

export function EconomyCountries() {
  const countries = useEconomyDirectory();
  if (countries.loading) return <ResearchSkeleton className="h-16 w-full" />;
  if (countries.error) return (
    <div className="flex items-center justify-between gap-3 text-sm text-muted" role="status">
      <p>Countries could not be loaded.</p>
      <Button variant="quiet" className="shrink-0 px-3 py-1.5" onClick={countries.reload}>Try again</Button>
    </div>
  );
  if (!countries.data?.length) return <p className="text-sm text-muted">No country workspaces are available.</p>;

  return (
    <ul className="grid gap-2">
      {countries.data.map((country) => {
        const geography = countryGeography[country.code];
        return (
          <li key={country.code}>
            <Link href={countryPath(country.code)} className="flex min-w-0 items-center gap-3 rounded-xl bg-card px-4 py-3 hover:bg-surface-hover">
              {geography && <span className="text-xl" aria-hidden="true">{geography.flag}</span>}
              <span className="min-w-0 flex-1">
                <span className="block text-sm font-semibold">{country.name}</span>
                <span className="block text-xs text-muted">
                  {[geography?.region, country.availability !== "AVAILABLE" && economyAvailability[country.availability]].filter(Boolean).join(" · ")}
                </span>
              </span>
              <ArrowRight size={16} className="shrink-0 text-muted" aria-hidden="true" />
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
