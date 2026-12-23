import type { PlatformContext } from "@/lib/sapio-platform";
import { isUuid } from "@/lib/sapio-sse";

const RETRY_TTL = 24 * 60 * 60 * 1000;

export type PendingSubmission = {
  clientMessageId: string;
  conversationId: string | null;
  userMessageId?: string;
  fingerprint: string;
  startedAt: number;
  platformContext?: PlatformContext;
  contextExpires?: number;
};

function key(userId: number, conversationId: string | null) {
  return `sapio.pending.${userId}.${conversationId ?? "new"}`;
}

export async function fingerprint(text: string) {
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(hash), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

export function readPending(userId: number, conversationId: string | null): PendingSubmission | null {
  try {
    const storageKey = key(userId, conversationId);
    const raw = sessionStorage.getItem(storageKey);
    if (!raw) return null;
    const value = JSON.parse(raw) as PendingSubmission;
    if (value.conversationId === conversationId && isUuid(value.clientMessageId)
        && (value.userMessageId === undefined || isUuid(value.userMessageId))
        && /^[\da-f]{64}$/.test(value.fingerprint) && typeof value.startedAt === "number"
        && value.startedAt <= Date.now() && Date.now() - value.startedAt < RETRY_TTL) return value;
    sessionStorage.removeItem(storageKey);
  } catch {
    // Storage is optional and may be denied by the browser.
  }
  return null;
}

export function savePending(userId: number, pending: PendingSubmission) {
  try {
    const prefix = `sapio.pending.${userId}.`;
    for (let index = sessionStorage.length - 1; index >= 0; index--) {
      const entry = sessionStorage.key(index);
      if (entry?.startsWith(prefix)) {
        const scope = entry.slice(prefix.length);
        readPending(userId, scope === "new" ? null : scope);
      }
    }
    sessionStorage.setItem(key(userId, pending.conversationId), JSON.stringify(pending));
  } catch {
    // Keep retry data in memory if session storage is unavailable.
  }
}

export function removePending(userId: number, conversationId: string | null, clientMessageId?: string) {
  try {
    if (!clientMessageId || readPending(userId, conversationId)?.clientMessageId === clientMessageId) {
      sessionStorage.removeItem(key(userId, conversationId));
    }
  } catch {
    // No persistent data to clean up.
  }
}
