import { api, apiResponse } from "@/lib/auth";
import type { PlatformContext } from "@/lib/sapio-platform";
import { readSapioEvents, type PlatformComponent, type SapioActivity, type SapioCitation, type SapioTool } from "@/lib/sapio-sse";

const conversationsPath = "/api/conversations";
const messagePageSize = 25;

export type Page<T> = {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

export type Conversation = { id: string; title: string; createdAt: string; updatedAt: string };
export type Message = {
  id: string;
  conversationId: string;
  role: "USER" | "ASSISTANT";
  content: string;
  createdAt: string;
  sequenceNumber: number;
  clientMessageId: string | null;
  activity?: SapioActivity[];
  tools?: SapioTool[];
  components?: PlatformComponent[];
  citations?: SapioCitation[];
  evidenceCount?: number;
  evidenceDocuments?: number;
};

export type MessageEvidence = {
  id: string;
  ordinal: number;
  role: "retrieved" | "in_context" | "cited" | string;
  evidenceId: string;
  citationNumber?: number;
  sourceId: string;
  sourceName: string;
  provider: string;
  type: string;
  title: string;
  url?: string;
  ticker?: string;
  company?: string;
  section?: string;
  page?: number;
  publicationDate?: string;
  fiscalPeriod?: string;
  snapshot?: string;
  snapshotAllowed: boolean;
  relevance?: string;
};

export class StreamHttpError extends Error {
  constructor(public readonly status: number) {
    super("Message submission failed.");
  }
}

export function getConversations(page: number, query: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ page: String(page), size: "20" });
  if (query.trim()) params.set("q", query.trim());
  return api<Page<Conversation>>(`${conversationsPath}?${params}`, { signal });
}

export function getConversation(id: string, signal?: AbortSignal) {
  return api<Conversation>(`${conversationsPath}/${encodeURIComponent(id)}`, { signal });
}

export function renameConversation(id: string, title: string) {
  return api<Conversation>(`${conversationsPath}/${encodeURIComponent(id)}`, {
    method: "PATCH", body: JSON.stringify({ title }),
  });
}

export function deleteConversation(id: string) {
  return api<void>(`${conversationsPath}/${encodeURIComponent(id)}`, { method: "DELETE" });
}

export function getMessageEvidence(conversationId: string, messageId: string, signal?: AbortSignal) {
  return api<MessageEvidence[]>(
    `${conversationsPath}/${encodeURIComponent(conversationId)}/messages/${encodeURIComponent(messageId)}/evidence`,
    { signal },
  );
}

export function getMessagePage(id: string, page: number, signal?: AbortSignal) {
  return api<Page<Message>>(`${conversationsPath}/${encodeURIComponent(id)}/messages?page=${page}&size=${messagePageSize}`, { signal });
}

export async function getLatestMessages(id: string, signal: AbortSignal): Promise<Pick<Page<Message>, "page" | "items">> {
  const first = await getMessagePage(id, 0, signal);
  if (!first.hasNext) return first;

  const latest = await getMessagePage(id, first.totalPages - 1, signal);
  if (latest.items[0]?.role !== "ASSISTANT") return latest;

  // If pagination split a turn, include the question and its server sequence.
  const previous = latest.page === 1 ? first : await getMessagePage(id, latest.page - 1, signal);
  return { page: previous.page, items: [...previous.items, ...latest.items] };
}

export async function openSubmission(input: { conversationId?: string; clientMessageId: string; content: string; platformContext?: PlatformContext },
                                     signal: AbortSignal) {
  const response = await apiResponse(`${conversationsPath}/messages/stream?activity=true`, {
    method: "POST",
    body: JSON.stringify(input),
    headers: { Accept: "text/event-stream" },
    signal,
  });
  const mediaType = response.headers.get("content-type")?.split(";", 1)[0].trim();
  if (!response.ok || mediaType !== "text/event-stream" || !response.body) {
    await response.body?.cancel().catch(() => undefined);
    throw new StreamHttpError(response.ok ? 502 : response.status);
  }
  return readSapioEvents(response.body);
}
