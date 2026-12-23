"use client";

import { useCallback, useEffect, useReducer, useRef } from "react";

type State<T> = {
  key: string | null;
  data: T | undefined;
  error: string | null;
  pending: boolean;
};

type Action<T> =
  | { type: "start"; key: string }
  | { type: "success"; key: string; data: T }
  | { type: "failure"; key: string; error: string }
  | { type: "replace"; update: (current: T | undefined) => T | undefined };

export type ApiQuery<T> = {
  data: T | undefined;
  error: string | null;
  /** True until the first answer for the current key. Stays false while reloading loaded data. */
  loading: boolean;
  /** True while a reload of data that is already shown is in flight. */
  refreshing: boolean;
  reload: () => void;
  /** Local update after a mutation (optimistic toggle, appended page) without refetching. */
  setData: (update: (current: T | undefined) => T | undefined) => void;
};

/**
 * Loads one resource for `key` and owns the loading, error, cancellation and stale-response
 * handling that every screen used to repeat. A new key aborts the previous request and never
 * shows the previous key's data. `key: null` means "nothing to load yet".
 *
 * `load` may change on every render; the latest one is used, and only `key` or `reload()`
 * trigger a request.
 */
export function useApiQuery<T>(
  key: string | null,
  load: (signal: AbortSignal) => Promise<T>,
  fallbackError = "Something went wrong. Try again.",
): ApiQuery<T> {
  const [state, dispatch] = useReducer(reducer<T>, { key: null, data: undefined, error: null, pending: false });
  const [version, bump] = useReducer((n: number) => n + 1, 0);
  const loadRef = useRef(load);
  const fallbackRef = useRef(fallbackError);

  useEffect(() => {
    loadRef.current = load;
    fallbackRef.current = fallbackError;
  });

  useEffect(() => {
    if (key == null) {
      return;
    }
    const controller = new AbortController();
    (async () => {
      dispatch({ type: "start", key });
      try {
        const data = await loadRef.current(controller.signal);
        if (!controller.signal.aborted) {
          dispatch({ type: "success", key, data });
        }
      } catch (err) {
        if (!controller.signal.aborted && !isAbortError(err)) {
          dispatch({ type: "failure", key, error: err instanceof Error && err.message ? err.message : fallbackRef.current });
        }
      }
    })();
    return () => controller.abort();
  }, [key, version]);

  const setData = useCallback((update: (current: T | undefined) => T | undefined) => {
    dispatch({ type: "replace", update });
  }, []);

  const current = key != null && state.key === key;
  return {
    data: current ? state.data : undefined,
    error: current ? state.error : null,
    loading: key != null && (!current || (state.pending && state.data === undefined)),
    refreshing: current && state.pending && state.data !== undefined,
    reload: bump,
    setData,
  };
}

function reducer<T>(state: State<T>, action: Action<T>): State<T> {
  switch (action.type) {
    case "start":
      return action.key === state.key
        ? { ...state, pending: true, error: null }
        : { key: action.key, data: undefined, error: null, pending: true };
    case "success":
      return action.key === state.key ? { key: action.key, data: action.data, error: null, pending: false } : state;
    case "failure":
      return action.key === state.key ? { ...state, error: action.error, pending: false } : state;
    case "replace":
      return { ...state, data: action.update(state.data) };
  }
}

export function isAbortError(err: unknown) {
  return err instanceof DOMException && err.name === "AbortError";
}
