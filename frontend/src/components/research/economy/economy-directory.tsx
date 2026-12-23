"use client";

import { createContext, useContext, type ReactNode } from "react";
import { listEconomyCountries, type EconomyCountry } from "@/lib/economy";
import { useApiQuery, type ApiQuery } from "@/lib/use-api-query";

const Directory = createContext<ApiQuery<EconomyCountry[]> | null>(null);

export function EconomyDirectory({ children }: { children: ReactNode }) {
  const countries = useApiQuery("economy-countries", listEconomyCountries);
  return <Directory.Provider value={countries}>{children}</Directory.Provider>;
}

export function useEconomyDirectory() {
  const directory = useContext(Directory);
  if (!directory) throw new Error("Economy directory requires the Economy layout");
  return directory;
}
