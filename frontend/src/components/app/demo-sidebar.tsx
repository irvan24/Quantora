"use client";

import Link from "next/link";
import {
  Moon, MoreHorizontal, PanelLeftClose, PanelLeftOpen, Plus, Search, Sun, X,
} from "lucide-react";
import { useEffect, useRef, useState, useSyncExternalStore } from "react";
import { ConversationDialog, type ConversationAction } from "@/components/sapio-ai/conversation-dialog";
import { groupConversations } from "@/components/sapio-ai/conversation-groups";
import { useConversations } from "@/components/sapio-ai/conversations-provider";
import type { Conversation } from "@/lib/sapio-api";
import { getServerTheme, getTheme, setTheme, subscribeToTheme } from "@/lib/theme";

const preferenceKey = "sapio.demo.sidebar.expanded";
const preferenceEvent = "sapio:demo-sidebar-change";
let expanded = true;

function getExpanded() {
  try {
    const stored = window.localStorage.getItem(preferenceKey);
    return stored === null ? true : stored === "true";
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

const railButton = "group relative flex shrink-0 items-center rounded-[10px] text-muted hover:bg-surface-raised hover:text-foreground focus-visible:outline-2 focus-visible:outline-link motion-safe:transition-colors";

export function DemoSidebar({ onClose }: { onClose?: () => void }) {
  const { history, activeId, openConversation } = useConversations();
  const expandedPreference = useSyncExternalStore(subscribe, getExpanded, () => true);
  const compact = !onClose && !expandedPreference;
  const theme = useSyncExternalStore(subscribeToTheme, getTheme, getServerTheme);
  const themeLabel = theme === "dark" ? "Switch to light mode" : "Switch to dark mode";
  const expandLabel = compact ? "Expand sidebar" : "Collapse sidebar";
  const [menuId, setMenuId] = useState<string | null>(null);
  const [action, setAction] = useState<ConversationAction | null>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    function closeMenu(event: MouseEvent) {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) setMenuId(null);
    }
    function onKey(event: KeyboardEvent) {
      if (event.key === "Escape") setMenuId(null);
    }
    document.addEventListener("mousedown", closeMenu);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", closeMenu);
      document.removeEventListener("keydown", onKey);
    };
  }, []);

  function startConversation() {
    onClose?.();
    openConversation(null);
  }

  function selectConversation(id: string) {
    onClose?.();
    setMenuId(null);
    openConversation(id);
  }

  function edit(conversation: Conversation, kind: "rename" | "delete") {
    setMenuId(null);
    setAction({ conversation, kind });
  }

  const groups = groupConversations(history.items);

  return (
    <aside className={`sapio-navigation flex h-full min-h-0 flex-col ${onClose ? "w-full" : `motion-safe:transition-[width] motion-safe:duration-[225ms] motion-safe:ease-[cubic-bezier(0.22,1,0.36,1)] ${compact ? "w-16" : "w-[260px]"}`}`}>
      <div className={`flex h-12 shrink-0 items-center ${compact ? "justify-center" : "justify-between px-3"}`}>
        {compact ? (
          <button type="button" className={`${railButton} size-9 justify-center`} aria-expanded={false} aria-label={expandLabel} onClick={toggleExpanded}>
            <PanelLeftOpen size={18} aria-hidden="true" />
          </button>
        ) : (
          <>
            <Link href="/sapio-ai" onClick={onClose} className="px-1 text-[17px] font-extrabold tracking-tight text-foreground">
              Sapio
            </Link>
            {onClose ? (
              <button type="button" className={`${railButton} size-9 justify-center`} onClick={onClose} aria-label="Close navigation" autoFocus>
                <X size={18} aria-hidden="true" />
              </button>
            ) : (
              <button type="button" className={`${railButton} size-9 justify-center`} aria-expanded={true} aria-label={expandLabel} onClick={toggleExpanded}>
                <PanelLeftClose size={18} aria-hidden="true" />
              </button>
            )}
          </>
        )}
      </div>

      <div className={`flex flex-col gap-2 ${compact ? "items-center px-2" : "px-3"}`}>
        <button
          type="button"
          onClick={startConversation}
          aria-label="New conversation"
          className={`${railButton} ${compact ? "size-9 justify-center" : "h-9 w-full gap-2.5 px-2.5 text-sm font-semibold text-foreground"}`}
        >
          <Plus size={16} aria-hidden="true" className="shrink-0" />
          {!compact && <span>New conversation</span>}
        </button>
        {!compact && (
          <label className="flex items-center gap-2 rounded-lg px-2.5 text-muted focus-within:bg-surface-raised">
            <Search size={15} aria-hidden="true" className="shrink-0" />
            <span className="sr-only">Search conversations</span>
            <input
              type="search"
              value={history.query}
              maxLength={160}
              placeholder="Search conversations"
              onChange={(event) => history.setQuery(event.target.value)}
              className="min-h-9 min-w-0 flex-1 bg-transparent text-sm outline-none placeholder:text-muted"
            />
          </label>
        )}
      </div>

      {!compact && (
        <nav aria-label="Conversation history" className="mt-3 min-h-0 flex-1 overflow-y-auto px-2 pb-3">
          {history.loading && !history.items.length && <p role="status" className="px-2 text-sm text-muted">Loading conversations…</p>}
          {!history.loading && !history.error && !history.items.length && (
            <p className="px-2 text-sm leading-6 text-muted">{history.query.trim() ? "No conversations match your search." : "No conversations yet."}</p>
          )}
          {Array.from(groups, ([label, items]) => (
            <section key={label} aria-label={label} className="mb-4">
              <h3 className="mb-1 px-2 text-[11px] font-semibold tracking-wide text-muted">{label}</h3>
              <ul>
                {items.map((item) => {
                  const active = item.id === activeId;
                  return (
                    <li key={item.id} className={`group relative flex items-center rounded-lg ${active ? "bg-surface-selected" : "hover:bg-surface-raised"}`}>
                      <button
                        type="button"
                        aria-current={active ? "page" : undefined}
                        className={`min-h-9 min-w-0 flex-1 truncate rounded-lg px-2 text-left text-sm focus-visible:outline-2 focus-visible:outline-link ${active ? "font-semibold text-foreground" : "text-secondary hover:text-foreground"}`}
                        title={item.title}
                        onClick={() => selectConversation(item.id)}
                      >
                        {item.title}
                      </button>
                      <div className="relative shrink-0 pr-1" ref={menuId === item.id ? menuRef : undefined}>
                        <button
                          type="button"
                          aria-label={`Conversation actions for ${item.title}`}
                          aria-haspopup="menu"
                          aria-expanded={menuId === item.id}
                          className={`grid size-8 place-items-center rounded-md text-muted hover:bg-surface-hover hover:text-foreground focus-visible:outline-2 focus-visible:outline-link ${menuId === item.id || active ? "opacity-100" : "opacity-100 md:opacity-0 md:group-hover:opacity-100 md:group-focus-within:opacity-100"}`}
                          onClick={() => setMenuId((current) => current === item.id ? null : item.id)}
                        >
                          <MoreHorizontal size={15} aria-hidden="true" />
                        </button>
                        {menuId === item.id && (
                          <div role="menu" className="absolute top-8 right-0 z-40 min-w-36 rounded-lg bg-surface-strong py-1">
                            <button type="button" role="menuitem" className="flex min-h-9 w-full items-center px-3 text-left text-sm text-secondary hover:bg-surface-hover hover:text-foreground" onClick={() => edit(item, "rename")}>
                              Rename
                            </button>
                            <button type="button" role="menuitem" className="flex min-h-9 w-full items-center px-3 text-left text-sm text-secondary hover:bg-surface-hover hover:text-foreground" onClick={() => edit(item, "delete")}>
                              Delete
                            </button>
                          </div>
                        )}
                      </div>
                    </li>
                  );
                })}
              </ul>
            </section>
          ))}
          {history.error && (
            <div className="space-y-1 px-2 text-sm">
              <p role="alert" className="text-muted">Could not load conversation history.</p>
              <button type="button" onClick={history.retryLoad} className="font-semibold text-link hover:text-link-hover">Try again</button>
            </div>
          )}
          {history.hasNext && !history.error && (
            <button type="button" disabled={history.loading} onClick={history.more} className="min-h-9 px-2 text-sm font-semibold text-link disabled:text-muted">
              {history.loading ? "Loading…" : "Load more"}
            </button>
          )}
        </nav>
      )}

      {compact && <div className="min-h-0 flex-1" />}

      <div className={`mt-auto flex flex-col gap-0.5 py-2 ${compact ? "items-center px-2" : "px-3"}`}>
        <button type="button" className={`${railButton} ${compact ? "size-9 justify-center" : "h-9 w-full gap-3 px-[11px] text-left text-sm"}`} aria-label={themeLabel} onClick={() => setTheme(theme === "dark" ? "light" : "dark")}>
          <Sun size={18} strokeWidth={1.7} aria-hidden="true" className="shrink-0 sapio-light:hidden" />
          <Moon size={18} strokeWidth={1.7} aria-hidden="true" className="hidden shrink-0 sapio-light:block" />
          {!compact && <span>{theme === "dark" ? "Light mode" : "Dark mode"}</span>}
        </button>
      </div>

      <ConversationDialog
        action={action}
        onClose={() => setAction(null)}
        onRenamed={() => history.reload()}
        onDeleted={(id) => {
          history.reload();
          if (id === activeId) openConversation(null);
        }}
      />
    </aside>
  );
}
