"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getConversations, type Conversation } from "@/lib/sapio-api";

type History = {
  query: string;
  items: Conversation[];
  page: number;
  hasNext: boolean;
  loading: boolean;
  error: boolean;
};

export function useSapioHistory(enabled = true) {
  const [query, setQueryState] = useState("");
  const queryRef = useRef("");
  const [history, setHistory] = useState<History>({ query: "", items: [], page: -1, hasNext: false, loading: true, error: false });
  const request = useRef<AbortController | null>(null);
  const failedPage = useRef(0);

  const load = useCallback(async (query: string, page: number) => {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    failedPage.current = page;
    setHistory((state) => query === state.query ? { ...state, loading: true, error: false }
      : { query, items: [], page: -1, hasNext: false, loading: true, error: false });
    try {
      const result = await getConversations(page, query, controller.signal);
      if (controller.signal.aborted) return;
      setHistory((state) => ({
        query, items: page === 0 ? result.items : [...new Map([...state.items, ...result.items].map((item) => [item.id, item])).values()],
        page: result.page, hasNext: result.hasNext, loading: false, error: false,
      }));
    } catch {
      if (!controller.signal.aborted) setHistory((state) => ({ ...state, loading: false, error: true }));
    }
  }, []);

  useEffect(() => {
    if (!enabled) return;
    const timer = window.setTimeout(() => { void load(query, 0); }, query ? 200 : 0);
    return () => {
      window.clearTimeout(timer);
      request.current?.abort();
    };
  }, [enabled, load, query]);

  const reload = useCallback(() => { void load(queryRef.current, 0); }, [load]);

  return {
    ...(history.query === query ? history
      : { items: [], page: -1, hasNext: false, loading: true, error: false }),
    query, reload,
    setQuery: (value: string) => { queryRef.current = value; setQueryState(value); },
    retryLoad: () => { void load(query, failedPage.current); },
    more: () => { if (history.hasNext && !history.loading) void load(query, history.page + 1); },
  };
}

export type SapioHistory = ReturnType<typeof useSapioHistory>;
