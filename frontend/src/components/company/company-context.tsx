"use client";

import { createContext, useContext } from "react";
import type { CompanyProfile } from "@/lib/instruments";

const CompanyContext = createContext<CompanyProfile | null>(null);

export const CompanyProvider = CompanyContext.Provider;

/** The company profile loaded once by the company workspace layout for every tab. */
export function useCompany() {
  const company = useContext(CompanyContext);
  if (!company) {
    throw new Error("useCompany must be used inside the company workspace layout");
  }
  return company;
}
