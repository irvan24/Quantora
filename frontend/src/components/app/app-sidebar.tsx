"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import {
  Bookmark, BookOpen, FileText, House, Map, Moon, PanelLeftClose, PanelLeftOpen,
  PieChart, Search, Settings, Sparkles, Star, Sun, X, type LucideIcon,
} from "lucide-react";
import { useSyncExternalStore } from "react";
import { platformContextFor, stagePlatformQuestion } from "@/lib/sapio-platform";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";
import { type AuthUser, displayName, initials } from "@/lib/auth";
import { getServerTheme, getTheme, setTheme, subscribeToTheme } from "@/lib/theme";

export const navigation = [
  [
    { href: "/home", label: "Home", icon: House },
    { href: SAPIO_AI_PATH, label: "Sapio AI", icon: Sparkles },
  ],
  [
    { href: "/plan", label: "My Plan", icon: Map },
    { href: "/learn", label: "Learn", icon: BookOpen },
  ],
  [
    { href: "/research", label: "Research", icon: Search },
    { href: "/watchlist", label: "Watchlist", icon: Star },
    { href: "/portfolio", label: "Portfolio", icon: PieChart },
  ],
  [
    { href: "/theses", label: "Theses", icon: FileText },
    { href: "/journal", label: "Journal", icon: Bookmark },
  ],
];

export const railButton = "group relative flex shrink-0 items-center rounded-[10px] text-muted hover:bg-surface-raised hover:text-foreground focus-visible:outline-2 focus-visible:outline-link motion-safe:transition-colors";

const preferenceKey = "sapio.sidebar.expanded";
const preferenceEvent = "sapio:sidebar-change";
let expanded = false;

function getExpanded() {
  try {
    return window.localStorage.getItem(preferenceKey) === "true";
  } catch {
    return expanded;
  }
}

function subscribe(listener: () => void) {
  window.addEventListener(preferenceEvent, listener);
  window.addEventListener("storage", listener);
  return () => {
    window.removeEventListener(preferenceEvent, listener);
    window.removeEventListener("storage", listener);
  };
}

function toggleExpanded() {
  expanded = !getExpanded();
  try {
    window.localStorage.setItem(preferenceKey, String(expanded));
  } catch {
    // The preference still works for this page when local storage is unavailable.
  }
  window.dispatchEvent(new Event(preferenceEvent));
}

function itemClass(active = false) {
  return `${railButton} h-9 w-full gap-3 px-[11px] text-left text-sm ${active ? "bg-surface-selected font-semibold text-foreground" : ""}`;
}

export function AppSidebar({ user, onClose }: {
  user: AuthUser;
  onClose?: () => void;
}) {
  const pathname = usePathname();
  const expandedPreference = useSyncExternalStore(subscribe, getExpanded, () => false);
  const compact = !onClose && !expandedPreference;
  const theme = useSyncExternalStore(subscribeToTheme, getTheme, getServerTheme);
  const themeLabel = theme === "dark" ? "Switch to light mode" : "Switch to dark mode";
  const expandLabel = compact ? "Expand sidebar" : "Collapse sidebar";
  const userName = displayName(user);

  return (
    <aside className={`sapio-navigation flex h-full flex-col gap-2 px-3 py-1 ${onClose ? "w-full" : `motion-safe:transition-[width] motion-safe:duration-[225ms] motion-safe:ease-[cubic-bezier(0.22,1,0.36,1)] ${compact ? "w-16" : "w-52"}`}`}>
      <div className={`flex h-11 shrink-0 items-center ${onClose ? "justify-between pl-3" : ""}`}>
        {onClose ? (
          <>
            <span className="text-[17px] font-extrabold tracking-tight">Sapio</span>
            <button type="button" className={`${railButton} h-9 w-10 justify-center`} onClick={onClose} aria-label="Close navigation" autoFocus>
              <X size={18} aria-hidden="true" />
            </button>
          </>
        ) : (
          <button type="button" className={itemClass()} aria-expanded={!compact} aria-label={expandLabel} onClick={toggleExpanded}>
            {compact ? <PanelLeftOpen size={18} aria-hidden="true" className="shrink-0" /> : <PanelLeftClose size={18} aria-hidden="true" className="shrink-0" />}
            <NavLabel compact={compact}>{expandLabel}</NavLabel>
          </button>
        )}
      </div>

      <nav aria-label="Main navigation" className="flex flex-col gap-2.5">
        {navigation.map((items) => (
          <div key={items[0].href} className="flex flex-col gap-0.5">
            {items.map((item) => (
              <NavItem key={item.href} {...item} compact={compact} onClick={onClose}
                onNavigate={item.href === SAPIO_AI_PATH && !pathname.startsWith(SAPIO_AI_PATH)
                  ? () => stagePlatformQuestion(user.id, "", platformContextFor(pathname)) : undefined} />
            ))}
          </div>
        ))}
      </nav>

      <div className="mt-auto flex flex-col gap-0.5 pt-2">
        <NavItem href="/settings" label="Settings" icon={Settings} onClick={onClose} compact={compact} />
        <button type="button" className={itemClass()} aria-label={themeLabel} onClick={() => setTheme(theme === "dark" ? "light" : "dark")}>
          <Sun size={18} strokeWidth={1.7} aria-hidden="true" className="shrink-0 sapio-light:hidden" />
          <Moon size={18} strokeWidth={1.7} aria-hidden="true" className="hidden shrink-0 sapio-light:block" />
          <NavLabel compact={compact}>{themeLabel}</NavLabel>
        </button>
        <Link href="/settings" aria-label={`Profile · ${userName}`} className={itemClass()} onClick={onClose}>
          <span aria-hidden="true" className="-ml-1.25 grid size-7 shrink-0 place-items-center rounded-full bg-surface-selected text-[10px] font-bold text-foreground">{initials(user)}</span>
          <NavLabel compact={compact}>{userName}</NavLabel>
        </Link>
      </div>
    </aside>
  );
}

function NavItem({ href, label, icon: Icon, onClick, onNavigate, compact }: {
  href: string;
  label: string;
  icon: LucideIcon;
  onClick?: () => void;
  onNavigate?: () => void;
  compact: boolean;
}) {
  const pathname = usePathname();
  const currentPage = pathname === href;
  const active = currentPage || pathname.startsWith(`${href}/`) || (href === "/research" && pathname.startsWith("/company/"));
  return (
    <Link href={href} onClick={onClick} onNavigate={onNavigate} aria-current={currentPage ? "page" : active ? "location" : undefined} className={itemClass(active)}>
      <Icon size={18} strokeWidth={1.7} className={active ? "shrink-0 text-link" : "shrink-0"} aria-hidden="true" />
      <NavLabel compact={compact}>{label}</NavLabel>
    </Link>
  );
}

function NavLabel({ compact, children }: { compact: boolean; children: string }) {
  return (
    <>
      <span className={`min-w-0 truncate motion-safe:transition-opacity motion-safe:duration-150 ${compact ? "opacity-0" : "opacity-100"}`}>{children}</span>
      {compact && <span aria-hidden="true" className="sapio-rail-tooltip pointer-events-none absolute top-1/2 left-full z-50 ml-2 hidden -translate-y-1/2 rounded-md bg-card px-2.5 py-1.5 text-xs whitespace-nowrap text-foreground group-hover:block group-focus-visible:block">
        {children}
      </span>}
    </>
  );
}
