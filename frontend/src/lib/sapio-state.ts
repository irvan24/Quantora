import type { PlatformComponent, SapioCitation } from "@/lib/sapio-sse";

export type DisplayMessage = {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  sequenceNumber?: number;
  clientMessageId?: string | null;
  pending?: boolean;
  components?: PlatformComponent[];
  citations?: SapioCitation[];
};

export function mergeMessages(current: DisplayMessage[], incoming: DisplayMessage[]): DisplayMessage[] {
  const byId = new Map(current.map((item) => [item.id, item]));
  const userIds = new Map(current.filter((item) => item.role === "USER" && item.clientMessageId)
    .map((item) => [item.clientMessageId, item.id]));
  for (const item of incoming) {
    if (item.role === "USER" && item.clientMessageId) {
      const previous = userIds.get(item.clientMessageId);
      if (previous && previous !== item.id) byId.delete(previous);
      userIds.set(item.clientMessageId, item.id);
    }
    byId.set(item.id, item);
  }
  return Array.from(byId.values()).sort((a, b) =>
    (a.sequenceNumber ?? Number.MAX_SAFE_INTEGER) - (b.sequenceNumber ?? Number.MAX_SAFE_INTEGER));
}

export const MAX_MESSAGE_LENGTH = 8000;

export function canSend(content: string) {
  return content.length <= MAX_MESSAGE_LENGTH && !content.includes("\0") && Boolean(content.trim());
}

export function sapioPath(id: string | null) {
  return id === null ? "/sapio-ai" : `/sapio-ai/${encodeURIComponent(id)}`;
}

export function sapioScope(path: string): string | null | undefined {
  if (path === "/sapio-ai") return null;
  if (path.startsWith("/sapio-ai/")) return path.slice("/sapio-ai/".length);
  return undefined;
}

export function httpFailure(status: number) {
  switch (status) {
    case 400: case 413: return { detail: "Check that the message is valid and within the length limit.", retryable: false };
    case 401: return { detail: "Your session expired. Sign in to continue.", retryable: false };
    case 404: return { detail: "This conversation is no longer available.", retryable: false };
    case 409: return { detail: "This conversation has a generation in progress or a conflicting submission. Wait a moment and retry.", retryable: true };
    default: return { detail: "The message could not be confirmed. Retry to check its status.", retryable: true };
  }
}
