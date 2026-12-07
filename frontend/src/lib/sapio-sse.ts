export type SapioEvent =
  | { type: "accepted"; conversationId: string; userMessageId: string; clientMessageId: string; title: string }
  | { type: "delta"; text: string }
  | { type: "done"; conversationId: string; assistantMessageId: string; replayed: boolean }
  | { type: "error"; code: string; detail: string; retryable: boolean };

export class IncompleteStreamError extends Error {
  constructor() {
    super("The response stream ended unexpectedly.");
  }
}

export function isUuid(value: unknown): value is string {
  return typeof value === "string" && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(value);
}

function decodeEvent(name: string, lines: string[]): SapioEvent {
  let payload: unknown;
  try {
    payload = JSON.parse(lines.join("\n"));
  } catch {
    throw new IncompleteStreamError();
  }
  if (payload === null || typeof payload !== "object" || Array.isArray(payload)) {
    throw new IncompleteStreamError();
  }
  const data = payload as Record<string, unknown>;
  switch (name) {
    case "accepted":
      if (isUuid(data.conversationId) && isUuid(data.userMessageId) && isUuid(data.clientMessageId) && typeof data.title === "string") {
        return { type: name, conversationId: data.conversationId, userMessageId: data.userMessageId,
          clientMessageId: data.clientMessageId, title: data.title };
      }
      break;
    case "delta":
      if (typeof data.text === "string") return { type: name, text: data.text };
      break;
    case "done":
      if (isUuid(data.conversationId) && isUuid(data.assistantMessageId) && typeof data.replayed === "boolean") {
        return { type: name, conversationId: data.conversationId, assistantMessageId: data.assistantMessageId, replayed: data.replayed };
      }
      break;
    case "error":
      if (typeof data.code === "string" && typeof data.detail === "string" && typeof data.retryable === "boolean") {
        return { type: name, code: data.code, detail: data.detail, retryable: data.retryable };
      }
  }
  throw new IncompleteStreamError();
}

const MAX_FRAME = 1_000_000;

export async function* readSapioEvents(stream: ReadableStream<Uint8Array>): AsyncGenerator<SapioEvent> {
  const reader = stream.getReader();
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let buffer = "";
  let name = "";
  let data: string[] = [];
  let frameLength = 0;
  let accepted: Extract<SapioEvent, { type: "accepted" }> | undefined;
  try {
    while (true) {
      const chunk = await reader.read();
      buffer += decoder.decode(chunk.value, { stream: !chunk.done });
      let start = 0;
      for (let cursor = 0; cursor < buffer.length; cursor++) {
        const separator = buffer[cursor];
        if (separator !== "\n" && separator !== "\r") continue;
        if (separator === "\r" && cursor + 1 === buffer.length && !chunk.done) break;
        const line = buffer.slice(start, cursor);
        if (separator === "\r" && buffer[cursor + 1] === "\n") cursor++;
        start = cursor + 1;
        frameLength += line.length + 1;
        if (frameLength > MAX_FRAME) throw new IncompleteStreamError();
        if (line === "") {
          if (data.length || name) {
            const event = decodeEvent(name, data);
            if (event.type === "accepted" ? accepted !== undefined : accepted === undefined) {
              throw new IncompleteStreamError();
            }
            if (event.type === "accepted") accepted = event;
            if (event.type === "done" && event.conversationId !== accepted?.conversationId) {
              throw new IncompleteStreamError();
            }
            yield event;
            if (event.type === "done" || event.type === "error") return;
          }
          name = "";
          data = [];
          frameLength = 0;
        } else {
          const colon = line.indexOf(":");
          const field = colon < 0 ? line : line.slice(0, colon);
          const value = colon < 0 ? "" : line.slice(colon + 1).replace(/^ /, "");
          if (field === "event") name = value;
          if (field === "data") data.push(value);
        }
      }
      buffer = buffer.slice(start);
      if (buffer.length + frameLength > MAX_FRAME || chunk.done) throw new IncompleteStreamError();
    }
  } finally {
    try {
      await reader.cancel();
    } catch {
      // The fetch may already have been aborted.
    } finally {
      reader.releaseLock();
    }
  }
}
