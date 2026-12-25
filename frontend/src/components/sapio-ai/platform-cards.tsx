"use client";

import Link from "next/link";
import { ArrowUpRight, BookOpen, Building2 } from "lucide-react";
import { api } from "@/lib/auth";
import { isDemoPublicPath, isPublicDemo } from "@/lib/demo";
import type { PlatformComponent } from "@/lib/sapio-sse";
import { useApiQuery } from "@/lib/use-api-query";

type Card = PlatformComponent & {
  title: string; description: string; route: string; detail?: string;
  symbol?: string; exchange?: string; sector?: string;
};

function validRoute(card: Card) {
  const slug = "[a-z0-9][a-z0-9-]{0,80}";
  const symbol = "[A-Z0-9][A-Z0-9.-]{0,19}";
  if (typeof card.route !== "string") return false;
  switch (card.type) {
    case "learning_card":
      if (card.resourceId === "learn-catalog") return card.route === "/learn/catalog";
      return card.route === "/learn" || new RegExp(`^/learn/${slug}/${slug}(?:/${slug})?$`).test(card.route);
    case "feature_card":
      if (card.resourceId.startsWith("conversation:")) {
        return card.route === "/sapio-ai/" + card.resourceId.slice(13)
          && /^\/sapio-ai\/[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(card.route);
      }
      return ["/home#thesis-health-heading", "/learn/glossary", "/research", "/theses", "/sapio-ai", "/watchlist", "/portfolio", "/plan", "/journal", "/settings"].includes(card.route);
    case "company_card":
      return new RegExp(`^/company/${symbol}$`).test(card.route);
    case "suggested_action":
      return new RegExp(`^/company/${symbol}/(?:financials|valuation|business|thesis)$`).test(card.route);
  }
  return false;
}

function PlatformCard({ component }: { component: PlatformComponent }) {
  const { data: card } = useApiQuery(component.resourceId, (signal) =>
    api<Card>(`/api/platform/resource?id=${encodeURIComponent(component.resourceId)}`, { signal, cache: "no-store" }));
  if (!card || card.type !== component.type || card.resourceId !== component.resourceId || !validRoute(card)) return null;
  if (isPublicDemo() && !isDemoPublicPath(card.route.split("#")[0] ?? card.route)) return null;
  const Icon = card.type === "learning_card" ? BookOpen : card.type === "company_card" ? Building2 : ArrowUpRight;
  const details = [card.symbol, card.exchange, card.sector, card.detail].filter(Boolean).join(" · ");
  return <Link href={card.route} className="flex items-start gap-3 rounded-xl border border-edge bg-card p-3 hover:border-link focus-visible:outline-2 focus-visible:outline-link">
    <Icon aria-hidden="true" size={17} className="mt-0.5 shrink-0 text-link" />
    <span className="min-w-0">
      <span className="block text-sm font-bold text-foreground">{card.title}</span>
      <span className="block text-xs leading-5 text-muted">{card.description}</span>
      {details && <span className="block text-xs text-link">{details}</span>}
    </span>
  </Link>;
}

export function PlatformCards({ components }: { components: PlatformComponent[] }) {
  return <div className="mt-2 grid max-w-lg gap-2">
    {components.map((component) => <PlatformCard key={component.resourceId} component={component} />)}
  </div>;
}
