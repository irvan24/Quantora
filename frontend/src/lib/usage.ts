import { api } from "@/lib/auth";

export type UsageMeter = {
  limit: number;
  used: number;
  remaining: number;
  resetsAt: string;
};

export type UsageSnapshot = {
  plan: "FREE" | "PRO" | string;
  concurrentGenerations: UsageMeter;
  chatMessages: UsageMeter;
  webSearches: UsageMeter;
  documentAnalyses: UsageMeter;
  deepResearch: UsageMeter;
};

export function getUsage(signal?: AbortSignal) {
  return api<UsageSnapshot>("/api/users/me/usage", { signal });
}
