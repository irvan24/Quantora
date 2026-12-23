"use client";

import { Sparkles } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useAuth } from "@/components/auth/auth-provider";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";
import { platformContextFor, stagePlatformQuestion } from "@/lib/sapio-platform";

export function AskAboutRatio({ label }: { label: string }) {
  const { user } = useAuth();
  const context = platformContextFor(usePathname(), label);
  if (!user || !context?.resourceId || !context.symbol) return null;
  const action = `Ask Sapio AI about ${label} for ${context.symbol}`;
  return (
    <Link href={SAPIO_AI_PATH} title={action} aria-label={action}
      onNavigate={() => stagePlatformQuestion(user.id, `How should I interpret the ${label} for ${context.symbol}?`, context)}
      className="inline-flex size-6 shrink-0 items-center justify-center rounded-md align-middle text-link hover:bg-surface-hover focus-visible:outline-2 focus-visible:outline-link">
      <Sparkles size={14} aria-hidden="true" />
    </Link>
  );
}
