"use client";

import { PanelLeftClose, Pencil, Plus, Search, Trash2, X } from "lucide-react";
import type { Conversation } from "@/lib/sapio-api";
import type { SapioHistory } from "./use-sapio-history";

export const iconButton = "size-10 shrink-0 place-items-center rounded-lg text-muted hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link";

function dayNumber(date: Date) {
  return Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) / 86_400_000;
}

function heading(value: string) {
  const days = dayNumber(new Date()) - dayNumber(new Date(value));
  if (days <= 0) return "Today";
  if (days === 1) return "Yesterday";
  if (days <= 7) return "Previous 7 days";
  if (days <= 30) return "Previous 30 days";
  return "Older";
}

export function SapioHistoryPanel({ history, activeId, onClose, onNew, onSelect, onEdit, drawer = false }: {
  history: SapioHistory;
  activeId: string | null;
  onClose: () => void;
  onNew: () => void;
  onSelect: (id: string) => void;
  onEdit: (conversation: Conversation, action: "rename" | "delete") => void;
  drawer?: boolean;
}) {
  const CloseIcon = drawer ? X : PanelLeftClose;
  const groups = new Map<string, Conversation[]>();
  for (const item of history.items) {
    const label = heading(item.updatedAt);
    const group = groups.get(label);
    if (group) group.push(item);
    else groups.set(label, [item]);
  }

  return (
    <div className="flex h-full min-h-0 flex-col">
      <div className="flex items-center justify-between gap-3 px-4 py-4">
        <h2 className="text-sm font-semibold tracking-wide">Sapio AI</h2>
        <button type="button" className={`grid ${iconButton}`} onClick={onClose} aria-label="Close conversation history" title="Close conversation history">
          <CloseIcon size={17} aria-hidden="true" />
        </button>
      </div>
      <div className="space-y-3 px-4">
        <button type="button" onClick={onNew} className="flex min-h-10 w-full items-center gap-2.5 rounded-lg border border-edge bg-card px-3 text-left text-sm font-semibold text-secondary hover:border-link/40 hover:text-foreground focus-visible:outline-2 focus-visible:outline-link">
          <Plus size={16} aria-hidden="true" />
          New conversation
        </button>
        <label className="flex items-center gap-2 rounded-lg border border-hairline px-2.5 text-muted focus-within:border-link/45">
          <Search size={15} aria-hidden="true" className="shrink-0" />
          <span className="sr-only">Search conversations</span>
          <input type="search" value={history.query} maxLength={160} placeholder="Search conversations"
            onChange={(event) => history.setQuery(event.target.value)}
            className="min-h-9 min-w-0 flex-1 bg-transparent text-sm outline-none placeholder:text-muted" />
        </label>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto px-3 py-5">
        {history.loading && !history.items.length && <p role="status" className="px-2 text-sm text-muted">Loading conversations…</p>}
        {!history.loading && !history.error && !history.items.length && (
          <p className="px-2 text-sm leading-6 text-muted">{history.query.trim() ? "No conversations match your search." : "No conversations yet."}</p>
        )}
        {Array.from(groups, ([label, items]) => (
          <section key={label} aria-label={label} className="mb-4">
            <h3 className="mb-1.5 px-2 text-xs font-semibold text-muted">{label}</h3>
            <ul>
              {items.map((item) => (
                <li key={item.id} className={`group flex items-center rounded-lg pr-1 ${item.id === activeId ? "bg-surface-selected" : "hover:bg-card"}`}>
                  <button type="button" aria-current={item.id === activeId ? "page" : undefined}
                    className="min-h-10 min-w-0 flex-1 truncate rounded-lg px-2 text-left text-sm text-secondary hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
                    title={item.title} onClick={() => onSelect(item.id)}>{item.title}</button>
                  <div className="flex shrink-0 items-center gap-0.5 opacity-100 focus-within:opacity-100 md:opacity-0 md:group-hover:opacity-100">
                    <button type="button" aria-label={`Rename ${item.title}`} title="Rename conversation"
                      className="grid size-8 place-items-center rounded-md text-muted hover:bg-surface-hover hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
                      onClick={() => onEdit(item, "rename")}><Pencil size={14} aria-hidden="true" /></button>
                    <button type="button" aria-label={`Delete ${item.title}`} title="Delete conversation"
                      className="grid size-8 place-items-center rounded-md text-muted hover:bg-surface-hover hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
                      onClick={() => onEdit(item, "delete")}><Trash2 size={14} aria-hidden="true" /></button>
                  </div>
                </li>
              ))}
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
      </div>
    </div>
  );
}
