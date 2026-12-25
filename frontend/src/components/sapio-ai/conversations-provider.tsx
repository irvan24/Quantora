"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { useAuth } from "@/components/auth/auth-provider";
import { sapioPath, sapioScope } from "@/lib/sapio-state";
import { useSapioHistory, type SapioHistory } from "./use-sapio-history";

export const OPEN_CONVERSATION_EVENT = "sapio:open-conversation";
export const CONVERSATIONS_CHANGED_EVENT = "sapio:conversations-changed";

type ConversationsContextValue = {
  history: SapioHistory;
  activeId: string | null;
  openConversation: (id: string | null) => void;
};

const ConversationsContext = createContext<ConversationsContextValue | null>(null);

export function ConversationsProvider({ children }: { children: React.ReactNode }) {
  const { user, ready } = useAuth();
  const history = useSapioHistory(Boolean(ready && user));
  const reloadHistory = history.reload;
  const pathname = usePathname();
  const router = useRouter();
  const scope = sapioScope(pathname);
  const [openedId, setOpenedId] = useState<string | null>(scope ?? null);
  const activeId = scope === undefined ? openedId : scope;

  useEffect(() => {
    function onOpen(event: Event) {
      const id = (event as CustomEvent<string | null>).detail ?? null;
      setOpenedId(id);
    }
    function onChanged() {
      reloadHistory();
    }
    window.addEventListener(OPEN_CONVERSATION_EVENT, onOpen);
    window.addEventListener(CONVERSATIONS_CHANGED_EVENT, onChanged);
    return () => {
      window.removeEventListener(OPEN_CONVERSATION_EVENT, onOpen);
      window.removeEventListener(CONVERSATIONS_CHANGED_EVENT, onChanged);
    };
  }, [reloadHistory]);

  const openConversation = useCallback((id: string | null) => {
    setOpenedId(id);
    const next = sapioPath(id);
    if (pathname === next || (id === null && (pathname === "/sapio-ai" || pathname === "/"))) {
      window.dispatchEvent(new CustomEvent(OPEN_CONVERSATION_EVENT, { detail: id }));
      return;
    }
    if (pathname === "/" || pathname.startsWith("/sapio-ai")) {
      window.dispatchEvent(new CustomEvent(OPEN_CONVERSATION_EVENT, { detail: id }));
      return;
    }
    router.push(next);
  }, [pathname, router]);

  const value = useMemo(
    () => ({ history, activeId, openConversation }),
    [history, activeId, openConversation],
  );

  return <ConversationsContext.Provider value={value}>{children}</ConversationsContext.Provider>;
}

export function useConversations() {
  const value = useContext(ConversationsContext);
  if (!value) throw new Error("ConversationsProvider is required.");
  return value;
}
