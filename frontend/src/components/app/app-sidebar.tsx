"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  Bookmark,
  BookOpen,
  FileText,
  House,
  Map,
  PieChart,
  Search,
  Settings,
  Sparkles,
  Star,
  type LucideIcon,
} from "lucide-react";
import { SparkleIcon } from "@/components/icons";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";

type AppSidebarProps = {
  onAsk: () => void;
  onClose?: () => void;
  compact?: boolean;
};

const navigation = [
  { label: "", items: [
    { href: "/home", label: "Home", icon: House },
    { href: SAPIO_AI_PATH, label: "Sapio AI", icon: Sparkles },
  ] },
  { label: "Your journey", items: [
    { href: "/plan", label: "My Plan", icon: Map },
    { href: "/learn", label: "Learn", icon: BookOpen },
  ] },
  { label: "Invest", items: [
    { href: "/research", label: "Research", icon: Search },
    { href: "/watchlist", label: "Watchlist", icon: Star },
    { href: "/portfolio", label: "Portfolio", icon: PieChart },
  ] },
  { label: "Reflect", items: [
    { href: "/theses", label: "Theses", icon: FileText },
    { href: "/journal", label: "Journal", icon: Bookmark },
  ] },
];

function navClass(active: boolean, compact: boolean) {
  return `group relative flex shrink-0 items-center rounded-[9px] text-sm focus-visible:outline-2 focus-visible:outline-link ${
    compact ? "size-9 justify-center" : "gap-3 px-[11px] py-[9px]"
  } ${
    active
      ? "bg-[#171A1F] font-semibold text-foreground"
      : "font-normal text-muted hover:bg-[#141719] hover:text-foreground"
  }`;
}

export function AppSidebar({ onAsk, onClose, compact = false }: AppSidebarProps) {
  return (
    <aside className={`flex h-full shrink-0 flex-col border-r border-hairline bg-panel motion-safe:transition-[width] motion-safe:duration-200 ${
      compact ? "w-[60px] items-center gap-3 py-4" : "w-[242px] gap-[26px] overflow-y-auto px-4 py-7"
    }`}>
      <div className={`flex items-center gap-[11px] ${compact ? "" : "px-2"}`}>
        <div className="grid size-[30px] shrink-0 place-items-center rounded-[9px] bg-[#191C21] text-[15px] font-semibold text-foreground">
          S
        </div>
        <span className={compact ? "sr-only" : "text-[13px] font-semibold tracking-[0.16em] text-foreground"}>SAPIOS</span>
      </div>

      <nav aria-label="Main navigation" className={`flex flex-col ${compact ? "gap-2" : "gap-[22px]"}`}>
        {navigation.map(({ label, items }) => (
          <div key={label} className={`flex flex-col gap-0.5 ${compact && label ? "border-t border-hairline pt-2" : ""}`}>
            {label && (
              <div className={compact ? "sr-only" : "px-[11px] pb-[7px] text-[10.5px] font-semibold tracking-[0.16em] text-faint uppercase"}>
                {label}
              </div>
            )}
            {items.map((item) => <NavItem key={item.href} {...item} compact={compact} onClick={onClose} />)}
          </div>
        ))}
      </nav>

      <div className={`mt-auto flex flex-col ${compact ? "gap-1" : "gap-4"}`}>
        <button
          type="button"
          onClick={onAsk}
          className={`${navClass(false, compact)} bg-[#14171B] text-secondary`}
        >
          <SparkleIcon />
          <NavLabel compact={compact}>Ask Sapios</NavLabel>
        </button>
        <NavItem href="/settings" label="Settings" icon={Settings} onClick={onClose} compact={compact} />
        {!compact && (
          <div className="px-[11px] text-xs leading-[1.55] text-dim">
            Better thinking.
            <br />
            Better investing.
          </div>
        )}
      </div>
    </aside>
  );
}

function NavItem({ href, label, icon: Icon, onClick, compact }: {
  href: string;
  label: string;
  icon: LucideIcon;
  onClick?: () => void;
  compact: boolean;
}) {
  const pathname = usePathname();
  const currentPage = pathname === href;
  const active = currentPage || pathname.startsWith(`${href}/`);
  return (
    <Link href={href} onClick={onClick} aria-current={currentPage ? "page" : active ? "location" : undefined} className={navClass(active, compact)}>
      <Icon size={16} strokeWidth={1.7} className={active ? "text-link" : undefined} aria-hidden="true" />
      <NavLabel compact={compact}>{label}</NavLabel>
    </Link>
  );
}

function NavLabel({ compact, children }: { compact: boolean; children: string }) {
  if (!compact) return children;

  return (
    <>
      <span className="sr-only">{children}</span>
      <span aria-hidden="true" className="pointer-events-none absolute top-1/2 left-full z-50 ml-2 hidden -translate-y-1/2 rounded-md border border-edge bg-card px-2.5 py-1.5 text-xs whitespace-nowrap text-foreground shadow-sm group-hover:block group-focus-visible:block">
        {children}
      </span>
    </>
  );
}
