export type PlatformContext = { section: string; resourceType: string; resourceId?: string; symbol?: string };

const slug = /^[a-z0-9][a-z0-9-]{0,80}$/;
const symbolPattern = /^[A-Z0-9][A-Z0-9.-]{0,19}$/;

export function platformContextFor(pathname: string): PlatformContext | undefined {
  const parts = pathname.split("/").filter(Boolean);
  if (parts[0] === "company" && symbolPattern.test(parts[1] ?? "")) {
    const symbol = parts[1];
    if (parts.length === 2) return { section: "company", resourceType: "listing", symbol };
    if (parts[2] === "financials" && (parts.length === 3 || (parts.length === 4 && parts[3] === "full"))) {
      return { section: "financial-statements", resourceType: "listing", symbol };
    }
    if (parts.length === 3 && parts[2] === "thesis") return { section: "thesis", resourceType: "draft", symbol };
    if (parts.length === 3 && ["valuation", "research"].includes(parts[2])) {
      return { section: parts[2], resourceType: "listing", symbol };
    }
  }
  if (pathname === "/research") return { section: "research", resourceType: "workspace" };
  if (parts[0] === "learn" && slug.test(parts.at(-1) ?? "")) {
    const resourceId = parts.at(-1)!;
    if (parts.length === 3 && parts[1] === "catalog") return { section: "learn", resourceType: "subject", resourceId };
    if (parts.length === 3 || parts.length === 4) {
      return { section: "learn", resourceType: parts.length === 3 ? "module" : "lesson", resourceId };
    }
  }
}

export function stagePlatformQuestion(userId: number, draft: string, context?: PlatformContext) {
  try {
    sessionStorage.setItem(`sapio.handoff.${userId}`, JSON.stringify({ draft, context, expires: Date.now() + 60_000 }));
  } catch {
    // The full chat is still available when local storage is denied.
  }
}

export function takePlatformQuestion(userId: number): { draft: string; context?: PlatformContext } | undefined {
  try {
    const key = `sapio.handoff.${userId}`;
    const raw = sessionStorage.getItem(key);
    sessionStorage.removeItem(key);
    if (!raw) return;
    const value = JSON.parse(raw);
    if (typeof value.draft === "string" && value.draft.length <= 8000 && value.expires > Date.now()) return value;
  } catch {
    // Handoff is optional.
  }
}

const contextLifetime = 2 * 60 * 60 * 1000;

function contextKey(userId: number, conversationId: string) {
  return `sapio.context.${userId}.${conversationId}`;
}

export function rememberConversationContext(userId: number, conversationId: string, context: PlatformContext) {
  try {
    sessionStorage.setItem(contextKey(userId, conversationId), JSON.stringify({
      context, expires: Date.now() + contextLifetime,
    }));
  } catch {
    // The conversation remains usable when session storage is denied.
  }
}

export function readConversationContext(userId: number, conversationId: string): PlatformContext | undefined {
  try {
    const key = contextKey(userId, conversationId);
    const raw = sessionStorage.getItem(key);
    if (!raw) return;
    const value = JSON.parse(raw);
    if (value.expires > Date.now()) return value.context;
    sessionStorage.removeItem(key);
  } catch {
    // The backend still validates every reference sent by the client.
  }
}

export function forgetConversationContext(userId: number, conversationId: string) {
  try {
    sessionStorage.removeItem(contextKey(userId, conversationId));
  } catch {
    // Storage is optional.
  }
}
