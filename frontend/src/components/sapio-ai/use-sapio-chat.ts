"use client";

import { usePathname } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, readSession } from "@/lib/auth";
import { getConversation, getLatestMessages, getMessagePage, openSubmission, StreamHttpError } from "@/lib/sapio-api";
import { fingerprint, readPending, removePending, savePending, type PendingSubmission } from "@/lib/sapio-retry";
import {
  contextLifetime, forgetConversationContext, readConversationReference, readPlatformContext,
  rememberConversationContext, takePlatformQuestion, type PageReference,
} from "@/lib/sapio-platform";
import { IncompleteStreamError, isUuid, mergeSapioTool, type SapioActivity, type SapioEvent, type SapioTool } from "@/lib/sapio-sse";
import { canSend, frenchChat, httpFailure, mergeMessages, sapioPath, sapioScope, streamFailureDetail, type DisplayMessage } from "@/lib/sapio-state";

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
  revealAll?: () => void;
};
type LiveResponse = {
  optimistic?: DisplayMessage;
  partial: string;
  french: boolean;
  stages: SapioActivity[];
  tools: SapioTool[];
  finishing?: boolean;
};

// Smooth buffered tool responses without delaying a finished answer by several seconds.
const revealIntervalMs = 25;
const revealTargetFrames = 20;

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
  const [reference, setReference] = useState<PageReference>();
  const [pageNotice, setPageNotice] = useState("");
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
    setReference(target ? readConversationReference(userId, target)
      : handoff?.context ? { context: handoff.context, expires: Date.now() + contextLifetime } : undefined);
    setPageNotice("");
    setDraft(handoff?.draft ?? "");
    setLive(null);
    // A fresh navigation must never replay a previous, unaccepted submission.
    const saved = handoff ? null : readPending(userId, target);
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

  useEffect(() => {
    if (!reference) return;
    const timer = window.setTimeout(() => {
      if (scope.current) forgetConversationContext(userId, scope.current);
      setReference(undefined);
      setPageNotice("Page context expired. Name the company or metric in your next question.");
    }, Math.max(0, reference.expires - Date.now()));
    return () => window.clearTimeout(timer);
  }, [reference, userId]);

  function clearReference() {
    if (scope.current) forgetConversationContext(userId, scope.current);
    setReference(undefined);
    setPageNotice("");
  }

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
    if (active.current || !canSend(content) || scope.current !== id || sapioScope(window.location.pathname) !== id) return;
    const run: Run = { scope: scope.current, controller: new AbortController() };
    const originalScope = run.scope;
    const clientMessageId = previous?.clientMessageId ?? crypto.randomUUID();
    const platformContext = previous ? readPlatformContext(previous.platformContext) : reference?.context;
    const contextExpires = previous ? previous.contextExpires ?? previous.startedAt + contextLifetime : reference?.expires;
    const french = frenchChat(content, thread.messages);
    if ((platformContext || previous?.platformContext) &&
        (!platformContext || !contextExpires || contextExpires <= Date.now() || contextExpires > Date.now() + contextLifetime)) {
      clearReference();
      if (previous) removePending(userId, run.scope, clientMessageId);
      setDraft(content);
      setRecovery({ detail: french ? "Contexte expiré. Précise le sujet avant de renvoyer le message."
        : "Page context expired. Specify the subject before sending again." });
      return;
    }
    setPageNotice("");
    let pending = previous;
    let accepted = Boolean(previous?.userMessageId);
    let responseText = "";
    let completed: Extract<SapioEvent, { type: "done" }> | undefined;
    let revealFinished: Promise<void> | undefined;
    let visibleLength = 0;
    let revealTimer: number | undefined;
    const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)");
    const optimistic: DisplayMessage = { id: clientMessageId, clientMessageId, role: "USER", content, pending: true };
    const current = () => active.current === run && sapioScope(window.location.pathname) === run.scope;

    active.current = run;
    setLive({ optimistic: accepted ? undefined : optimistic, partial: "", french, stages: [], tools: [] });
    setRecovery(null);
    setDraft("");

    function publishPartial(end: number) {
      visibleLength = end;
      const partial = responseText.slice(0, end);
      setLive((response) => response && { ...response, partial });
    }

    function cancelReveal() {
      window.clearTimeout(revealTimer);
      revealTimer = undefined;
      run.revealAll?.();
    }

    function scheduleReveal() {
      if (revealTimer !== undefined || visibleLength === responseText.length) return;
      if (reducedMotion.matches || document.hidden) {
        publishPartial(responseText.length);
        run.revealAll?.();
        return;
      }
      revealTimer = window.setTimeout(() => {
        revealTimer = undefined;
        if (!current() || run.controller.signal.aborted) {
          cancelReveal();
          return;
        }
        // Give a long, already-buffered answer more characters per frame.
        const stride = Math.max(2, Math.ceil(responseText.length / revealTargetFrames));
        let end = reducedMotion.matches || document.hidden ? responseText.length : Math.min(responseText.length, visibleLength + stride);
        // Keep UTF-16 surrogate pairs together when a frame ends inside one.
        const next = responseText.charCodeAt(end);
        if (next >= 0xdc00 && next <= 0xdfff) end++;
        publishPartial(end);
        if (end === responseText.length) run.revealAll?.();
        else scheduleReveal();
      }, revealIntervalMs);
    }

    run.controller.signal.addEventListener("abort", cancelReveal, { once: true });

    function reportActivity(stage: SapioActivity) {
      setLive((response) => response && response.stages.at(-1) !== stage
        ? { ...response, stages: [...response.stages.slice(-5), stage] } : response);
    }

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
        setRecovery({ detail: french ? "Saisis le message original à l’identique pour réessayer." : "Enter the exact original message to retry this submission.", pending: previous });
        setDraft(content);
        return;
      }
      if (readSession()?.user.id !== userId) {
        fail(httpFailure(401, french).detail, false);
        return;
      }
      pending = previous ?? { clientMessageId, conversationId: run.scope, fingerprint: hash, startedAt: Date.now(),
        platformContext, contextExpires };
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
          setLive((response) => response && { ...response, optimistic: undefined });
          onHistoryChanged();
        } else if (event.type === "activity") {
          reportActivity(event.stage);
        } else if (event.type === "tool") {
          setLive((response) => response && { ...response, tools: mergeSapioTool(response.tools, event) });
        } else if (event.type === "delta") {
          if (!responseText && event.text) reportActivity("writing");
          responseText += event.text;
          scheduleReveal();
        } else if (event.type === "done") {
          if (!event.replayed && !responseText.trim()) throw new IncompleteStreamError();
          removePending(userId, run.scope, clientMessageId);
          if (platformContext && event.contextStatus === "unavailable") {
            clearReference();
            setPageNotice(french ? "Page indisponible. Le contexte a été retiré."
              : "Sapio could not verify the page. Its context was removed.");
          } else if (platformContext && contextExpires && contextExpires > Date.now() && !event.replayed) {
            rememberConversationContext(userId, event.conversationId, platformContext, contextExpires);
            setReference({ context: platformContext, expires: contextExpires });
          }
          completed = event;
          if (!event.replayed && visibleLength < responseText.length && !reducedMotion.matches) {
            revealFinished = new Promise<void>((resolve) => { run.revealAll = resolve; });
            setLive((response) => response && { ...response, finishing: true });
          }
          break;
        } else {
          fail(streamFailureDetail(event.code, event.detail, french), event.retryable);
          break;
        }
      }
      if (completed && current()) {
        if (!completed.replayed) {
          if (revealFinished) await revealFinished;
          if (!current() || run.controller.signal.aborted) return;
          const answer: DisplayMessage = {
            id: completed.assistantMessageId, role: "ASSISTANT", content: responseText,
            activity: completed.activity, tools: completed.tools, components: completed.components, citations: completed.citations,
            evidenceCount: completed.evidenceCount, evidenceDocuments: completed.evidenceDocuments,
          };
          setThread((state) => ({ ...state, messages: mergeMessages(state.messages, [answer]) }));
        }
        // Reconcile assigned sequence numbers, or load the prior answer on a completed replay.
        void refresh(completed.conversationId, true);
        onHistoryChanged();
      }
    } catch (error) {
      if (run.controller.signal.aborted) {
        fail(french ? "Génération arrêtée. Réessaie pour reprendre l’envoi." : "Generation stopped. Retry to resume this submission.", true);
      } else if (error instanceof StreamHttpError) {
        const problem = httpFailure(error.status, french);
        fail(problem.detail, problem.retryable);
      } else {
        fail(french ? "La réponse a été interrompue ou n’a pas pu être confirmée. Réessaie pour vérifier son état."
          : "The response was interrupted or could not be confirmed. Retry to check its status.", true);
      }
    } finally {
      run.controller.signal.removeEventListener("abort", cancelReveal);
      cancelReveal();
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
    forgetConversationContext(userId, target);
    if (scope.current === target) select(null);
  }

  const visible = thread.id === id;
  return {
    thread: visible ? thread : emptyThread(id), draft: visible ? draft : "", setDraft, live: visible ? live : null,
    recovery: visible ? recovery : null, loadingOlder, olderProblem,
    reference: visible ? reference : undefined, pageNotice: visible ? pageNotice : "", clearReference,
    select, loadOlder, retry, dismissRecovery, forget,
    send: () => { if (!recovery?.pending) return start(draft); },
    stop: () => {
      const run = active.current;
      if (run?.revealAll) run.revealAll();
      else run?.controller.abort();
    },
    refresh: () => { if (thread.id) void refresh(thread.id); },
    rename: (target: string, title: string) => setThread((state) => state.id === target ? { ...state, title } : state),
  };
}
