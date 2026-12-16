import { api, apiResponse } from "@/lib/auth";
import { isUuid, readSseFrames } from "@/lib/sapio-sse";

const path = "/api/research";
export const MAX_RESEARCH_QUESTION = 4000;
const statuses = ["running", "interrupted", "completed", "partial", "abstained", "failed", "cancelled"] as const;
export type ResearchStatus = typeof statuses[number];
export type ResearchRun = {
  id: string;
  conversationId: string;
  assistantMessageId: string | null;
  status: ResearchStatus;
  canResume: boolean;
};

const kinds = ["financial", "document", "web", "extract"] as const;
type Kind = typeof kinds[number];
export type Task = { taskId: string; kind: Kind; label: string };
export type ResearchEvent =
  | { type: "plan"; tasks: Task[] }
  | { type: "task"; taskId: string; status: "running" | "completed" | "failed" | "unavailable" }
  | { type: "source"; title: string }
  | { type: "phase"; phase: "verification" | "synthesis" | "recovery" }
  | { type: "status"; run: ResearchRun };

export const researchCapability = (signal: AbortSignal) => api<{ enabled: boolean }>(`${path}/capabilities`, { signal });
export const latestResearch = (id: string, signal: AbortSignal) =>
  api<ResearchRun | undefined>(`${path}/conversation/${encodeURIComponent(id)}`, { signal });
export const researchStatus = (id: string, signal: AbortSignal) => api<ResearchRun>(`${path}/${id}`, { signal });
export const startResearch = (content: string, clientMessageId: string, conversationId?: string) =>
  api<ResearchRun>(path, { method: "POST", body: JSON.stringify({ content, clientMessageId, conversationId }) });
export const researchAction = (id: string, action: "cancel" | "resume") =>
  api<ResearchRun>(`${path}/${id}/${action}`, { method: "POST" });

function record(value: unknown): Record<string, unknown> | undefined {
  return typeof value === "object" && value !== null && !Array.isArray(value) ? value as Record<string, unknown> : undefined;
}

function text(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0 && value.length <= 480;
}

function taskId(value: unknown): value is string {
  return typeof value === "string" && /^[0-9a-f]{24}$/.test(value);
}

function decode(name: string, body: unknown, runId: string): ResearchEvent | undefined {
  const data = record(body);
  if (!data || data.version !== 1) return;
  if (name === "status") {
    const run = record(data.run);
    if (run?.id === runId && isUuid(run.conversationId) && typeof run.status === "string"
        && statuses.includes(run.status as ResearchStatus) && typeof run.canResume === "boolean"
        && (run.assistantMessageId === null || isUuid(run.assistantMessageId))) {
      return { type: "status", run: run as ResearchRun };
    }
    return;
  }
  if (data.runId !== runId) return;
  if (name === "plan" && Array.isArray(data.tasks)) {
    const tasks = data.tasks.slice(0, 6).flatMap((value: unknown) => {
      const row = record(value);
      return row && taskId(row.taskId) && kinds.includes(row.kind as Kind) && text(row.label)
        ? [{ taskId: row.taskId, kind: row.kind as Kind, label: row.label }] : [];
    });
    return { type: "plan", tasks };
  }
  if (taskId(data.taskId)) {
    if (name === "task_started") return { type: "task", taskId: data.taskId, status: "running" };
    if (name === "task_completed") return { type: "task", taskId: data.taskId, status: "completed" };
    if (name === "task_failed") {
      return { type: "task", taskId: data.taskId, status: data.status === "unavailable" ? "unavailable" : "failed" };
    }
    if (name === "source" && text(data.title)) return { type: "source", title: data.title };
  }
  if (name === "verification") return { type: "phase", phase: "verification" };
  if (name === "progress" && (data.phase === "synthesis" || data.phase === "recovery")) {
    return { type: "phase", phase: data.phase };
  }
}

export async function* watchResearch(id: string, cursor: string, signal: AbortSignal) {
  const response = await apiResponse(`${path}/${id}/events?after=${encodeURIComponent(cursor)}`, {
    headers: { Accept: "text/event-stream" }, signal,
  });
  const mediaType = response.headers.get("content-type")?.split(";", 1)[0].trim();
  if (!response.ok || !response.body || mediaType !== "text/event-stream") {
    await response.body?.cancel().catch(() => undefined);
    throw new Error("Research updates are unavailable.");
  }
  for await (const frame of readSseFrames(response.body)) {
    const event = decode(frame.name, JSON.parse(frame.data.join("\n")), id);
    yield { event, cursor: frame.id && /^\d{1,19}$/.test(frame.id) ? frame.id : undefined };
  }
}
