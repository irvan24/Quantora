import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import {
  latestResearch, researchAction, researchCapability, researchStatus, startResearch, watchResearch,
  type ResearchEvent, type ResearchRun, type Task,
} from "@/lib/sapio-research";

type Progress = { tasks: Record<string, Task & { status: "pending" | "running" | "completed" | "failed" | "unavailable" }>;
                  sources: string[]; phase?: "verification" | "synthesis" | "recovery" };
const empty: Progress = { tasks: {}, sources: [] };

function updateProgress(state: Progress, event: ResearchEvent): Progress {
  if (event.type === "plan") {
    return { ...state, tasks: { ...state.tasks, ...Object.fromEntries(event.tasks.map((task) =>
      [task.taskId, { ...task, status: state.tasks[task.taskId]?.status ?? "pending" }])) } };
  }
  if (event.type === "task" && state.tasks[event.taskId]) {
    return { ...state, tasks: { ...state.tasks, [event.taskId]: { ...state.tasks[event.taskId], status: event.status } } };
  }
  if (event.type === "source" && !state.sources.includes(event.title)) {
    return { ...state, sources: [...state.sources, event.title].slice(0, 24) };
  }
  if (event.type === "phase") return { ...state, phase: event.phase };
  return state;
}

export function useSapioResearch(conversationId: string | null, onReport: () => void) {
  const [enabled, setEnabled] = useState(false);
  const [run, setRun] = useState<ResearchRun | null>(null);
  const [updates, setUpdates] = useState<{ runId: string; progress: Progress }>();
  const [busy, setBusy] = useState(false);
  const [issue, setIssue] = useState<{ conversationId: string | null; message: string }>();
  const problem = issue?.conversationId === conversationId ? issue.message : "";
  const setProblem = useCallback((message: string) => {
    setIssue(message ? { conversationId, message } : undefined);
  }, [conversationId]);
  const refresh = useRef(onReport);
  const pending = useRef<{ id: string; content: string; conversation: string | null } | null>(null);
  const writing = useRef(false);
  const conversation = useRef<string | null | undefined>(conversationId);
  useLayoutEffect(() => {
    refresh.current = onReport;
    conversation.current = conversationId;
    return () => { conversation.current = undefined; };
  }, [conversationId, onReport]);
  const visible = run?.conversationId === conversationId ? run : null;
  const runId = visible?.id;
  const progress = updates && updates.runId === runId ? updates.progress : empty;
  const [watchVersion, setWatchVersion] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    void researchCapability(controller.signal).then(result => setEnabled(result.enabled)).catch(() => undefined);
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    if (enabled && conversationId) {
      void latestResearch(conversationId, controller.signal).then(latest => {
        if (!controller.signal.aborted && latest?.conversationId === conversationId) {
          setRun(current => current?.conversationId === conversationId && current.status === "running" ? current : latest);
        }
      }).catch(() => undefined);
    }
    return () => controller.abort();
  }, [conversationId, enabled]);

  useEffect(() => {
    const controller = new AbortController();
    let snapshot = empty;
    if (!runId) return;
    let last = "0";
    async function observe(id: string) {
      let failures = 0;
      while (!controller.signal.aborted) {
        try {
          for await (const frame of watchResearch(id, last, controller.signal)) {
            if (controller.signal.aborted) return;
            if (frame.cursor) last = frame.cursor;
            if (frame.event?.type === "status") {
              setRun(frame.event.run);
              if (frame.event.run.assistantMessageId) refresh.current();
              return;
            }
            if (frame.event) {
              snapshot = updateProgress(snapshot, frame.event);
              setUpdates({ runId: id, progress: snapshot });
            }
          }
          failures = 0;
        } catch {
          if (controller.signal.aborted) return;
          failures++;
          if (failures >= 3) {
            setProblem("Research updates disconnected. Reconnect to check the run.");
            return;
          }
        }
        try {
          const status = await researchStatus(id, controller.signal);
          if (!controller.signal.aborted && status.status !== "running") {
            setRun(status);
            if (status.assistantMessageId) refresh.current();
            // The next event stream drains any events written just before status committed.
          }
        } catch {
          if (controller.signal.aborted) return;
        }
        await new Promise(resolve => setTimeout(resolve, 750 * (1 + failures)));
      }
    }
    void observe(runId);
    return () => controller.abort();
  }, [runId, watchVersion, setProblem]);

  async function start(content: string, select: (id: string) => void, clear: () => void) {
    if (writing.current) return;
    writing.current = true;
    setBusy(true);
    setProblem("");
    const current = pending.current;
    const input = current?.content === content && current.conversation === conversationId
      ? current : { content, conversation: conversationId, id: crypto.randomUUID() };
    pending.current = input;
    try {
      const created = await startResearch(content, input.id, conversationId ?? undefined);
      pending.current = null;
      if (conversation.current !== conversationId) return;
      setRun(created);
      clear();
      select(created.conversationId);
      if (created.conversationId === conversationId) refresh.current();
    } catch (error) {
      if (conversation.current === conversationId) setProblem(error instanceof Error ? error.message : "Could not start research.");
    } finally {
      writing.current = false;
      setBusy(false);
    }
  }

  async function act(action: "cancel" | "resume") {
    if (!visible || writing.current) return;
    writing.current = true;
    setBusy(true);
    setProblem("");
    try {
      const changed = await researchAction(visible.id, action);
      if (conversation.current !== changed.conversationId) return;
      setRun(changed);
      if (action === "resume") setWatchVersion(value => value + 1);
    } catch {
      if (conversation.current === conversationId) setProblem(`Could not ${action} this research run.`);
    } finally {
      writing.current = false;
      setBusy(false);
    }
  }

  return { enabled, run: visible, progress, busy, problem, start, act,
           reconnect: () => { setProblem(""); setWatchVersion(value => value + 1); } };
}
