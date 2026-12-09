"use client";

import { usePathname } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/auth";
import { getConversation, getLatestMessages, getMessagePage, openSubmission, StreamHttpError } from "@/lib/sapio-api";
import { fingerprint, readPending, removePending, savePending, type PendingSubmission } from "@/lib/sapio-retry";
import { takePlatformQuestion, type PlatformContext } from "@/lib/sapio-platform";
import { IncompleteStreamError, isUuid } from "@/lib/sapio-sse";
import { canSend, httpFailure, mergeMessages, sapioPath, sapioScope, type DisplayMessage } from "@/lib/sapio-state";

type Thread = {
  id: string | null;
  title?: string;
  messages: DisplayMessage[];
  olderPage: number;
  loading?: boolean;
  problem?: string;
};

type Recovery = { detail: string; pending?: PendingSubmission; content?: string };
type Run = {
  scope: string | null;
  controller: AbortController;
};
type LiveResponse = { optimistic?: DisplayMessage; partial: string };

function emptyThread(id: string | null): Thread {
  return { id, messages: [], olderPage: -1, loading: id !== null };
}

export function useSapioChat(userId: number, onHistoryChanged: () => void) {
  const pathname = usePathname();
  const id = sapioScope(pathname) ?? null;
  const [thread, setThread] = useState<Thread>(() => emptyThread(id));
  const [draft, setDraft] = useState("");
  const [live, setLive] = useState<LiveResponse | null>(null);
  const [recovery, setRecovery] = useState<Recovery | null>(null);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [olderProblem, setOlderProblem] = useState(false);
  const scope = useRef<string | null | undefined>(undefined);
  const incomingContext = useRef<PlatformContext | undefined>(undefined);
  const active = useRef<Run | null>(null);
  const loading = useRef<AbortController | null>(null);
  const older = useRef<AbortController | null>(null);

  const refresh = useCallback(async (conversationId: string, reconcile = false) => {
    loading.current?.abort();
    const controller = new AbortController();
    loading.current = controller;
    if (!reconcile) setThread(emptyThread(conversationId));
    try {
      if (!isUuid(conversationId)) throw new ApiError(404, "Conversation not found");
      const [conversation, page] = await Promise.all([
        getConversation(conversationId, controller.signal), getLatestMessages(conversationId, controller.signal),
      ]);
      if (controller.signal.aborted || scope.current !== conversationId) return;
      setThread((current) => ({
        id: conversationId, title: conversation.title,
        messages: reconcile && current.id === conversationId
          ? mergeMessages(current.messages, page.items) : page.items,
        olderPage: reconcile && current.id === conversationId && current.messages.length > 0
          ? Math.min(current.olderPage, page.page - 1) : page.page - 1,
      }));
    } catch (error) {
      if (controller.signal.aborted || scope.current !== conversationId) return;
      const missing = error instanceof ApiError && error.status === 404;
      const problem = missing ? "This conversation is no longer available." : "Could not load this conversation.";
      setThread((current) => ({
        ...(missing ? emptyThread(conversationId) : current), loading: false, problem,
      }));
    } finally {
      if (loading.current === controller) loading.current = null;
    }
  }, []);

  const setScope = useCallback((target: string | null, reset = false) => {
    if (!reset && scope.current === target) return;
    active.current?.controller.abort();
    active.current = null;
    loading.current?.abort();
    older.current?.abort();
    older.current = null;
    scope.current = target;
    setLoadingOlder(false);
    setOlderProblem(false);
    setThread(emptyThread(target));
    const handoff = target === null ? takePlatformQuestion(userId) : undefined;
    incomingContext.current = handoff?.context;
    setDraft(handoff?.draft ?? "");
    setLive(null);
    const saved = readPending(userId, target);
    setRecovery(saved ? { detail: "The last response was interrupted or not confirmed.", pending: saved } : null);
    if (target) void refresh(target);
  }, [refresh, userId]);

  useEffect(() => {
    let current = true;
    queueMicrotask(() => { if (current) setScope(id); });
    return () => { current = false; };
  }, [id, setScope]);

  useEffect(() => () => {
    active.current?.controller.abort();
    active.current = null;
    loading.current?.abort();
    older.current?.abort();
    scope.current = undefined;
  }, []);

  function select(target: string | null) {
    if (target === null && scope.current === null) removePending(userId, null);
    setScope(target, target === null);
    if (window.location.pathname !== sapioPath(target)) window.history.pushState(null, "", sapioPath(target));
  }

  async function loadOlder(beforeInsert: () => void) {
    if (!thread.id || thread.olderPage < 0 || older.current) return;
    const target = thread.id;
    const controller = new AbortController();
    older.current = controller;
    setLoadingOlder(true);
    setOlderProblem(false);
    try {
      const page = await getMessagePage(target, thread.olderPage, controller.signal);
      if (controller.signal.aborted || scope.current !== target) return;
      beforeInsert();
      setThread((current) => ({
        ...current, messages: mergeMessages(current.messages, page.items), olderPage: page.page - 1,
      }));
    } catch {
      if (!controller.signal.aborted && scope.current === target) setOlderProblem(true);
    } finally {
      if (older.current === controller) {
        older.current = null;
        setLoadingOlder(false);
      }
    }
  }

  async function start(content: string, previous?: PendingSubmission) {
    if (active.current || !canSend(content) || scope.current === undefined) return;
    const run = { scope: scope.current, controller: new AbortController() };
    const originalScope = run.scope;
    const clientMessageId = previous?.clientMessageId ?? crypto.randomUUID();
    const platformContext = previous ? previous.platformContext : incomingContext.current;
    incomingContext.current = undefined;
    let pending = previous;
    let accepted = Boolean(previous?.userMessageId);
    let responseText = "";
    const optimistic: DisplayMessage = { id: clientMessageId, clientMessageId, role: "USER", content, pending: true };
    const current = () => active.current === run && sapioScope(window.location.pathname) === run.scope;

    active.current = run;
    setLive({ optimistic: accepted ? undefined : optimistic, partial: "" });
    setRecovery(null);
    setDraft("");

    function fail(detail: string, retryable: boolean) {
      if (!current()) return;
      if (!retryable) removePending(userId, run.scope, clientMessageId);
      setRecovery({ detail, pending: retryable ? pending : undefined, content });
      if (!accepted) setDraft(content);
      if (run.scope) void refresh(run.scope, true);
    }

    try {
      const hash = await fingerprint(content);
      if (!current() || run.controller.signal.aborted) {
        run.controller.signal.throwIfAborted();
        return;
      }
      if (previous && hash !== previous.fingerprint) {
        setRecovery({ detail: "Enter the exact original message to retry this submission.", pending: previous });
        setDraft(content);
        return;
      }
      pending = previous ?? { clientMessageId, conversationId: run.scope, fingerprint: hash, startedAt: Date.now(), platformContext };
      savePending(userId, pending);
      const events = await openSubmission({
        ...(run.scope ? { conversationId: run.scope } : {}), clientMessageId, content, platformContext,
      }, run.controller.signal);

      for await (const event of events) {
        if (!current()) break;
        if (event.type === "accepted") {
          if (event.clientMessageId !== clientMessageId || (run.scope && event.conversationId !== run.scope)) {
            throw new IncompleteStreamError();
          }
          accepted = true;
          pending = { ...pending, conversationId: event.conversationId, userMessageId: event.userMessageId };
          savePending(userId, pending);
          if (!run.scope) {
            removePending(userId, originalScope, clientMessageId);
            run.scope = event.conversationId;
            scope.current = event.conversationId;
            window.history.replaceState(null, "", sapioPath(event.conversationId));
          }
          const persisted = { ...optimistic, id: event.userMessageId, pending: false };
          setThread((state) => ({
            ...state, id: event.conversationId, title: event.title, loading: false,
            messages: state.messages.some((message) => message.id === persisted.id)
              ? state.messages : mergeMessages(state.messages, [persisted]),
          }));
          setLive({ partial: "" });
          onHistoryChanged();
        } else if (event.type === "delta") {
          responseText += event.text;
          setLive({ partial: responseText });
        } else if (event.type === "done") {
          removePending(userId, run.scope, clientMessageId);
          if (!event.replayed) {
            const answer: DisplayMessage = { id: event.assistantMessageId, role: "ASSISTANT", content: responseText, components: event.components, citations: event.citations };
            setThread((state) => ({ ...state, messages: mergeMessages(state.messages, [answer]) }));
          }
          // Reconcile assigned sequence numbers, or load the prior answer on a completed replay.
          void refresh(event.conversationId, true);
          onHistoryChanged();
          break;
        } else {
          fail(event.detail, event.retryable);
          break;
        }
      }
    } catch (error) {
      if (run.controller.signal.aborted) {
        fail("Generation stopped. Retry to resume this submission.", true);
      } else if (error instanceof StreamHttpError) {
        const problem = httpFailure(error.status);
        fail(problem.detail, problem.retryable);
      } else {
        fail("The response was interrupted or could not be confirmed. Retry to check its status.", true);
      }
    } finally {
      if (active.current === run) {
        active.current = null;
        setLive(null);
      }
    }
  }

  function retry() {
    if (!recovery?.pending) return;
    const saved = recovery.pending;
    const original = thread.messages.find((message) => message.id === saved.userMessageId)?.content;
    const content = original ?? recovery.content ?? draft;
    if (!canSend(content)) {
      setRecovery({ ...recovery, detail: "Enter the exact original message to retry this submission." });
      return;
    }
    void start(content, saved);
  }

  function dismissRecovery() {
    if (recovery?.pending) removePending(userId, thread.id, recovery.pending.clientMessageId);
    setRecovery(null);
  }

  function forget(target: string) {
    removePending(userId, target);
    if (scope.current === target) select(null);
  }

  return {
    thread: thread.id === id ? thread : emptyThread(id), draft, setDraft, live, recovery, loadingOlder, olderProblem,
    select, loadOlder, retry, dismissRecovery, forget,
    send: () => recovery?.pending ? retry() : start(draft),
    stop: () => active.current?.controller.abort(),
    refresh: () => { if (thread.id) void refresh(thread.id); },
    rename: (target: string, title: string) => setThread((state) => state.id === target ? { ...state, title } : state),
  };
}
