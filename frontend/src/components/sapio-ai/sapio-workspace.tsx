"use client";

import { ArrowDown, ArrowUp, BookOpen, Compass, FastForward, PanelLeftOpen, Scale, Square, Target, X } from "lucide-react";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useAuth } from "@/components/auth/auth-provider";
import { SparkleIcon } from "@/components/icons";
import { deleteConversation, renameConversation, type Conversation } from "@/lib/sapio-api";
import { Button } from "@/components/ui/button";
import { contextLabel } from "@/lib/sapio-platform";
import { canSend, MAX_MESSAGE_LENGTH } from "@/lib/sapio-state";
import { MAX_RESEARCH_QUESTION } from "@/lib/sapio-research";
import { AgentThinking } from "./agent-thinking";
import { iconButton, SapioHistoryPanel } from "./sapio-history";
import { SapioMessage } from "./sapio-message";
import { SapioResearchProgress } from "./sapio-research-progress";
import { useSapioResearch } from "./use-sapio-research";
import { useSapioChat } from "./use-sapio-chat";
import { useSapioHistory } from "./use-sapio-history";

const suggestions = [
  { label: "Understand a financial concept", prompt: "Explain free cash flow with a simple example. How is it different from net income?", icon: BookOpen },
  { label: "Explore an investment strategy", prompt: "How do a broad index strategy and a concentrated portfolio differ in risk and diversification?", icon: Compass },
  { label: "Challenge my investment thesis", prompt: "Help me stress-test my investment thesis. What assumptions and counterarguments should I examine?", icon: Target },
  { label: "Learn how to value a company", prompt: "Walk me through valuing a company with discounted cash flow, including the assumptions that matter most.", icon: Scale },
];

export function SapioWorkspace() {
  const { user } = useAuth();
  return user ? <Workspace key={user.id} userId={user.id} /> : null;
}

function Workspace({ userId }: { userId: number }) {
  const history = useSapioHistory();
  const chat = useSapioChat(userId, history.reload);
  const { thread, draft, setDraft, live, recovery } = chat;
  const research = useSapioResearch(thread.id, () => { chat.refresh(); history.reload(); });
  const [researchMode, setResearchMode] = useState(false);
  const deepResearch = research.enabled && researchMode && !recovery?.pending;
  const researchActive = research.run?.status === "running" || research.busy;
  const draftLimit = deepResearch ? MAX_RESEARCH_QUESTION : MAX_MESSAGE_LENGTH;
  const [historyOpen, setHistoryOpen] = useState<boolean | null>(null);
  const [nearBottom, setNearBottom] = useState(true);
  const [action, setAction] = useState<{ conversation: Conversation; kind: "rename" | "delete" } | null>(null);
  const [title, setTitle] = useState("");
  const [actionError, setActionError] = useState(false);
  const [actionBusy, setActionBusy] = useState(false);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const drawerRef = useRef<HTMLDialogElement>(null);
  const actionRef = useRef<HTMLDialogElement>(null);
  const scroller = useRef<HTMLDivElement>(null);
  const follow = useRef(true);
  const scrollThread = useRef(thread.id);
  const olderAnchor = useRef<{ height: number; top: number } | null>(null);

  const panelVisibility = historyOpen === true ? "md:block" : historyOpen === false ? "" : "xl:block";
  const expandVisibility = historyOpen === true ? "hidden" : historyOpen === false ? "hidden md:grid" : "hidden md:grid xl:hidden";
  const active = thread.id !== null || live !== null;
  const blocked = thread.loading || Boolean(thread.problem && thread.messages.length === 0);
  const allowSend = !recovery?.pending && canSend(draft) && draft.length <= draftLimit && !blocked && !researchActive;
  const optimistic = live?.optimistic;
  const partial = live?.partial;

  useLayoutEffect(() => {
    const element = scroller.current;
    if (!element) return;
    if (scrollThread.current !== thread.id) {
      scrollThread.current = thread.id;
      olderAnchor.current = null;
      follow.current = true;
    }
    if (olderAnchor.current) {
      const anchor = olderAnchor.current;
      olderAnchor.current = null;
      element.scrollTop = anchor.top + element.scrollHeight - anchor.height;
    } else if (follow.current) {
      element.scrollTop = element.scrollHeight;
    }
  }, [thread.id, thread.messages, optimistic, partial, live?.stages, live?.tools, recovery, research.run?.status, research.progress]);

  useEffect(() => {
    if (action && actionRef.current && !actionRef.current.open) actionRef.current.showModal();
  }, [action]);

  useEffect(() => {
    const desktop = window.matchMedia("(min-width: 48rem)");
    function closeDrawer() {
      if (desktop.matches) drawerRef.current?.close();
    }
    desktop.addEventListener("change", closeDrawer);
    return () => desktop.removeEventListener("change", closeDrawer);
  }, []);

  function updateDraft(text: string) {
    setDraft(text);
    inputRef.current?.focus();
  }

  function goTo(id: string | null) {
    drawerRef.current?.close();
    follow.current = true;
    olderAnchor.current = null;
    setNearBottom(true);
    setResearchMode(false);
    chat.select(id);
  }

  function edit(conversation: Conversation, kind: "rename" | "delete") {
    drawerRef.current?.close();
    setTitle(conversation.title);
    setActionError(false);
    setAction({ conversation, kind });
  }

  async function applyAction() {
    if (!action || actionBusy || (action.kind === "rename" && !title.trim())) return;
    setActionBusy(true);
    setActionError(false);
    try {
      if (action.kind === "rename") {
        const updated = await renameConversation(action.conversation.id, title.trim());
        chat.rename(updated.id, updated.title);
      } else {
        await deleteConversation(action.conversation.id);
        chat.forget(action.conversation.id);
      }
      actionRef.current?.close();
      history.reload();
    } catch {
      setActionError(true);
    } finally {
      setActionBusy(false);
    }
  }

  function submit() {
    if (!allowSend || live) return;
    follow.current = true;
    setNearBottom(true);
    if (deepResearch) {
      void research.start(draft, id => { goTo(id); history.reload(); }, () => {
        setDraft("");
        setResearchMode(false);
      });
    } else {
      void chat.send();
    }
  }

  function readScroll() {
    const element = scroller.current;
    if (!element) return;
    const atBottom = element.scrollHeight - element.scrollTop - element.clientHeight < 96;
    follow.current = atBottom;
    setNearBottom(atBottom);
  }

  const stopLabel = live?.finishing
    ? live.french ? "Afficher toute la réponse" : "Show full response"
    : "Stop generation";

  const composer = (
    <div>
      {recovery && (
        <div className="mb-3 rounded-xl border border-edge bg-card px-4 py-3 text-sm text-secondary">
          <p role="alert">{recovery.detail}</p>
          {recovery.pending && <p className="mt-1 text-xs text-muted">Retry the original submission or dismiss to send a new message.</p>}
          <div className="mt-1 flex gap-4">
            {recovery.pending && (
              <button type="button" className="min-h-8 font-semibold text-link hover:text-link-hover focus-visible:outline-2 focus-visible:outline-link"
                onClick={() => { follow.current = true; chat.retry(); }}>Retry</button>
            )}
            <button type="button" className="min-h-8 text-muted hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
              onClick={chat.dismissRecovery}>Dismiss</button>
          </div>
        </div>
      )}
      {research.problem && !research.run && <p role="alert" className="mb-2 text-sm text-secondary">{research.problem}</p>}
      <form className="sapio-chat-composer rounded-[18px] bg-card px-4 pt-3 pb-2.5 focus-within:bg-card-alt sm:px-5"
        onSubmit={(event) => { event.preventDefault(); submit(); }}>
        {deepResearch ? (
          <p role="status" className="mb-2 text-xs text-muted">Include the company and time period. Deep Research uses only your question, without page context or chat history.</p>
        ) : chat.reference ? (
          <div className="mb-2 flex items-center gap-2 text-xs text-secondary">
            <span role="status" className="min-w-0 break-words">From {contextLabel(chat.reference.context)}</span>
            <Button variant="quiet" className="grid size-7 shrink-0 place-items-center focus-visible:outline-2 focus-visible:outline-link"
              disabled={Boolean(live || recovery?.pending)} onClick={chat.clearReference} aria-label="Remove page context" title="Remove page context">
              <X size={14} aria-hidden="true" />
            </Button>
          </div>
        ) : chat.pageNotice && <p role="status" className="mb-2 text-xs text-muted">{chat.pageNotice}</p>}
        <label htmlFor="sapio-draft" className="sr-only">Message Sapio AI</label>
        <textarea
          ref={inputRef}
          id="sapio-draft"
          value={draft}
          maxLength={draftLimit}
          disabled={Boolean(live) || Boolean(blocked) || researchActive}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault();
              submit();
            }
          }}
          rows={1}
          placeholder={deepResearch ? "Enter a financial research question…" : "Ask anything about investing..."}
          className="block field-sizing-content min-h-8 max-h-40 w-full resize-none bg-transparent pt-1.5 text-base leading-6 text-foreground placeholder:text-soft/96 sm:text-sm"
        />
        <div className="mt-2 flex items-center justify-between gap-2">
          <div className="flex min-w-0 items-center gap-3">
            {research.enabled && (
              <button type="button" aria-pressed={deepResearch} disabled={Boolean(live) || researchActive || Boolean(recovery?.pending)}
                onClick={() => setResearchMode(value => !value)}
                className={`rounded-lg border px-2 py-1 text-xs font-medium focus-visible:outline-2 focus-visible:outline-link disabled:opacity-50 ${deepResearch ? "border-link/40 bg-link/10 text-link" : "border-edge text-muted hover:text-foreground"}`}>
                <Compass size={14} className="mr-1 inline" aria-hidden="true" />Deep Research
              </button>
            )}
            <span role="status" className="text-xs text-muted">
              {research.busy ? "Updating research…" :
                draft.length > draftLimit - 200 ? `${draft.length} / ${draftLimit}` : ""}
            </span>
          </div>
          {live ? (
            <button type="button" onClick={chat.stop} aria-label={stopLabel} title={stopLabel}
              className="grid size-9 shrink-0 place-items-center rounded-full bg-link text-on-link hover:bg-link-hover focus-visible:outline-2 focus-visible:outline-link">
              {live.finishing
                ? <FastForward size={15} aria-hidden="true" />
                : <Square size={14} fill="currentColor" aria-hidden="true" />}
            </button>
          ) : (
            <button type="submit" disabled={!allowSend} aria-label="Send message" title="Send message"
              className="grid size-9 shrink-0 place-items-center rounded-full bg-link text-on-link hover:bg-link-hover focus-visible:outline-2 focus-visible:outline-link disabled:bg-link/15 disabled:text-link/60">
              <ArrowUp size={18} aria-hidden="true" />
            </button>
          )}
        </div>
      </form>
      <p className="mt-2.5 text-center text-xs leading-relaxed text-soft/92">
        AI-generated insights may contain errors. Always verify important financial information.
      </p>
    </div>
  );

  const sidebar = {
    history, activeId: thread.id, onNew: () => goTo(null), onSelect: goTo, onEdit: edit,
  };

  return (
    <section aria-label="Sapio AI workspace" className="flex min-h-0 min-w-0 flex-1 overflow-hidden">
      <aside aria-label="Conversation history" className={`hidden w-[248px] shrink-0 border-r border-hairline bg-panel ${panelVisibility}`}>
        <SapioHistoryPanel {...sidebar} onClose={() => setHistoryOpen(false)} />
      </aside>

      <dialog ref={drawerRef} aria-label="Conversation history" className="fixed inset-y-0 left-0 m-0 h-dvh max-h-none w-[min(85vw,300px)] max-w-none border-r border-edge bg-panel p-0 text-foreground backdrop:bg-black/60 md:hidden">
        <SapioHistoryPanel {...sidebar} drawer onClose={() => drawerRef.current?.close()} />
      </dialog>

      <dialog ref={actionRef} aria-labelledby="sapio-action-title" onClose={() => { setAction(null); setActionError(false); }}
        className="m-auto w-[min(calc(100%-2rem),420px)] rounded-2xl border border-edge bg-panel p-5 text-foreground backdrop:bg-black/60">
        {action && (
          <form onSubmit={(event) => { event.preventDefault(); void applyAction(); }}>
            <h2 id="sapio-action-title" className="text-base font-semibold">{action.kind === "rename" ? "Rename conversation" : "Delete conversation?"}</h2>
            {action.kind === "rename" ? (
              <label className="mt-4 block text-sm text-muted">
                Title
                <input value={title} onChange={(event) => setTitle(event.target.value)} maxLength={160} required
                  className="mt-1 block min-h-10 w-full rounded-lg border border-edge bg-input px-3 text-sm text-foreground outline-none focus:border-link" />
              </label>
            ) : <p className="mt-3 text-sm leading-6 break-words text-muted">“{action.conversation.title}” and its messages will be permanently deleted.</p>}
            {actionError && <p role="alert" className="mt-3 text-sm text-secondary">Could not update this conversation. Try again.</p>}
            <div className="mt-5 flex justify-end gap-3">
              <button type="button" onClick={() => actionRef.current?.close()} className="min-h-9 rounded-lg px-3 text-sm text-muted hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link">Cancel</button>
              <button type="submit" disabled={actionBusy || (action.kind === "rename" && !title.trim())}
                className="min-h-9 rounded-lg bg-link px-3 text-sm font-bold text-on-link hover:bg-link-hover focus-visible:outline-2 focus-visible:outline-link disabled:opacity-50">
                {actionBusy ? "Saving…" : action.kind === "rename" ? "Save title" : "Delete"}
              </button>
            </div>
          </form>
        )}
      </dialog>

      <div className="relative flex min-w-0 flex-1 flex-col">
        <div className="flex min-h-14 shrink-0 items-center gap-2 px-3 sm:px-5">
          <button type="button" className={`grid ${iconButton} md:hidden`} aria-label="Open conversation history" title="Open conversation history" onClick={() => drawerRef.current?.showModal()}>
            <PanelLeftOpen size={18} aria-hidden="true" />
          </button>
          <button type="button" className={`${iconButton} ${expandVisibility}`} aria-label="Expand conversation history" title="Expand conversation history" onClick={() => setHistoryOpen(true)}>
            <PanelLeftOpen size={18} aria-hidden="true" />
          </button>
          {thread.title && <h1 className="truncate text-sm font-semibold text-secondary">{thread.title}</h1>}
        </div>

        {active ? (
          <>
            <div className="relative flex min-h-0 flex-1 flex-col">
              <div ref={scroller} onScroll={readScroll} className="min-h-0 flex-1 overflow-y-auto [overflow-anchor:none]">
                <div className="mx-auto flex min-h-full w-full max-w-[820px] flex-col gap-7 px-5 pt-4 pb-8 sm:px-10">
                  {thread.loading && <p role="status" className="text-sm text-muted">Loading messages…</p>}
                  {thread.problem && (
                    <div className="rounded-xl border border-edge bg-card p-4 text-sm">
                      <p role="alert" className="text-secondary">{thread.problem}</p>
                      <div className="mt-2 flex gap-4">
                        <button type="button" className="text-link hover:text-link-hover" onClick={chat.refresh}>Try again</button>
                        <button type="button" className="text-muted hover:text-foreground" onClick={() => goTo(null)}>New conversation</button>
                      </div>
                    </div>
                  )}
                  {thread.olderPage >= 0 && (
                    <div className="text-center text-sm">
                      <button type="button" disabled={chat.loadingOlder} className="min-h-9 rounded-lg px-3 text-link hover:bg-card focus-visible:outline-2 focus-visible:outline-link disabled:text-muted"
                        onClick={() => { void chat.loadOlder(() => {
                          const element = scroller.current;
                          if (element) olderAnchor.current = { height: element.scrollHeight, top: element.scrollTop };
                        }); }}>
                        {chat.loadingOlder ? "Loading…" : chat.olderProblem ? "Retry loading older messages" : "Load older messages"}
                      </button>
                      {chat.olderProblem && <p role="alert" className="text-muted">Could not load older messages.</p>}
                    </div>
                  )}
                  {thread.messages.map((message) => <SapioMessage key={message.id} message={message} conversationId={thread.id} />)}
                  {optimistic && <SapioMessage message={optimistic} conversationId={thread.id} />}
                  <SapioResearchProgress research={research} />
                  {live && (
                    <SapioMessage message={{ id: "stream", role: "ASSISTANT", content: live.partial }} streaming
                      activity={<AgentThinking stages={live.stages} tools={live.tools} french={live.french}
                        answering={Boolean(live.partial) || live.stages.includes("writing")} />} />
                  )}
                </div>
              </div>
              {!nearBottom && !blocked && (
                <button type="button" aria-label="Scroll to latest message" title="Scroll to latest message"
                  className="absolute bottom-3 left-1/2 grid size-10 -translate-x-1/2 place-items-center rounded-full border border-edge bg-card text-link shadow focus-visible:outline-2 focus-visible:outline-link"
                  onClick={() => { follow.current = true; setNearBottom(true); const element = scroller.current; if (element) element.scrollTop = element.scrollHeight; }}>
                  <ArrowDown size={18} aria-hidden="true" />
                </button>
              )}
            </div>
            {!blocked && <div className="mx-auto w-full max-w-[820px] shrink-0 px-5 pt-2 pb-4 sm:px-10">{composer}</div>}
          </>
        ) : (
          <div className="min-h-0 flex-1 overflow-y-auto">
            <div className="mx-auto flex min-h-full w-full max-w-[820px] flex-col justify-center px-5 pt-4 pb-[clamp(2rem,10vh,6rem)] sm:px-10">
              <div className="flex flex-col items-center text-center">
                <div aria-hidden="true" className="grid size-11 place-items-center rounded-full border border-link/25 bg-card"><SparkleIcon /></div>
                <h1 className="mt-5 text-pretty text-[clamp(1.7rem,4vw,2.4rem)] leading-tight font-semibold tracking-[-0.045em]">What are we exploring today?</h1>
                <p className="mt-2.5 text-sm text-muted sm:text-[15px]">Your intelligent financial research companion.</p>
              </div>
              <div className="mt-8">{composer}</div>
              <ul aria-label="Suggested prompts" className="mx-auto mt-6 grid max-w-full grid-cols-1 gap-1 min-[540px]:grid-cols-2 min-[540px]:gap-x-5">
                {suggestions.map(({ label, prompt, icon: Icon }) => (
                  <li key={label}>
                    <button type="button" onClick={() => updateDraft(prompt)} className="flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-left text-sm text-secondary hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link">
                      <Icon size={16} strokeWidth={1.6} aria-hidden="true" className="shrink-0 text-link" />
                      {label}
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
