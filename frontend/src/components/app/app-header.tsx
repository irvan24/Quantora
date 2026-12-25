"use client";

import { ChevronRight, Menu } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { navigation, railButton } from "@/components/app/app-sidebar";
import { InstrumentSearch } from "@/components/app/instrument-search";
import { researchSections } from "@/components/research/research-sections";
import { useConversations } from "@/components/sapio-ai/conversations-provider";
import { isPublicDemo } from "@/lib/demo";
import { openDemoWelcome } from "@/lib/demo-welcome";
import { sapioScope } from "@/lib/sapio-state";

function getBreadcrumb(pathname: string) {
  const [section, detail, subsection, leaf] = pathname.split("/").filter(Boolean);
  if (section === "company" && detail) {
    const page = { financials: "Financials", research: "Research", valuation: "Valuation", thesis: "Thesis" }[subsection];
    return { label: page ? `${detail.toUpperCase()} · ${page}` : detail.toUpperCase(), parent: "Research", href: "/research" };
  }

  const href = `/${section}`;
  const label = navigation.flat().find((item) => item.href === href)?.label ?? "Settings";
  if (section === "research" && detail) {
    const space = researchSections.find((item) => item.href === `/research/${detail}`);
    if (space) return { label: space.label, parent: label, href };
  }
  if (section === "plan" && detail === "edit") return { label: "Edit plan", parent: label, href };
  if (section === "learn" && detail) {
    const segment = leaf ?? subsection ?? detail;
    const name = segment.replace(/-/g, " ").replace(/^./, (letter) => letter.toUpperCase());
    return { label: name, parent: label, href };
  }
  return { label };
}

function DemoHeader({ onMenu }: { onMenu: () => void }) {
  const pathname = usePathname();
  const { history, activeId } = useConversations();
  const conversation = history.items.find((item) => item.id === activeId);
  const title = pathname.startsWith("/settings")
    ? "Settings"
    : conversation?.title ?? (sapioScope(pathname) ? "Conversation" : "Sapio AI");

  return (
    <header className="flex h-11 shrink-0 items-center gap-2 px-1 md:px-2">
      <button type="button" className={`${railButton} size-9 justify-center md:hidden`} aria-label="Open navigation" aria-haspopup="dialog" aria-controls="sapio-navigation" onClick={onMenu}>
        <Menu size={19} aria-hidden="true" />
      </button>
      <Link href="/sapio-ai" className="rounded-sm px-1 text-[17px] font-extrabold tracking-tight md:hidden">Sapio</Link>
      <h1 className="min-w-0 truncate text-sm font-medium text-secondary">{title}</h1>
      <button
        type="button"
        onClick={openDemoWelcome}
        className="ml-auto shrink-0 rounded-lg px-2 py-1.5 text-xs text-muted hover:bg-surface-raised hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
      >
        About this demo
      </button>
    </header>
  );
}

function PlatformHeader({ onMenu }: { onMenu: () => void }) {
  const crumb = getBreadcrumb(usePathname());

  return (
    <header className="grid h-[52px] shrink-0 grid-cols-[auto_minmax(0,1fr)_minmax(4.5rem,1fr)] items-center gap-2 px-1 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_minmax(0,1fr)] md:gap-4 md:px-2">
      <div className="flex min-w-0 items-center gap-1.5">
        <button type="button" className={`${railButton} size-9 justify-center md:hidden`} aria-label="Open navigation" aria-haspopup="dialog" aria-controls="sapio-navigation" onClick={onMenu}>
          <Menu size={19} aria-hidden="true" />
        </button>
        <Link href="/home" className="rounded-sm px-1 text-[17px] font-extrabold tracking-tight">Sapio</Link>
      </div>
      <nav aria-label="Breadcrumb" className="flex min-w-0 items-center justify-center gap-1.5 text-xs md:text-sm">
        {crumb.parent && (
          <>
            <Link href={crumb.href} className="hidden shrink-0 rounded-sm text-muted hover:text-foreground md:block">{crumb.parent}</Link>
            <ChevronRight className="hidden shrink-0 text-dim md:block" size={13} aria-hidden="true" />
          </>
        )}
        <span aria-current="page" className="truncate font-semibold" title={crumb.label}>{crumb.label}</span>
      </nav>
      <div className="flex min-w-0 justify-end">
        <InstrumentSearch variant="topbar" placeholder="Search" />
      </div>
    </header>
  );
}

export function AppHeader({ onMenu }: { onMenu: () => void }) {
  return isPublicDemo() ? <DemoHeader onMenu={onMenu} /> : <PlatformHeader onMenu={onMenu} />;
}
