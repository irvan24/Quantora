export type PlatformContext = { section: string; resourceType: string; resourceId?: string; symbol?: string };
export type PageReference = { context: PlatformContext; expires: number };

const slug = /^[a-z0-9][a-z0-9-]{0,80}$/;
const symbolPattern = /^[A-Z0-9][A-Z0-9.-]{0,19}$/;
const workspaceRoutes = new Map<string, [string, string?]>([
  ["/home", ["home"]], ["/plan", ["plan"]], ["/plan/edit", ["plan"]], ["/settings", ["settings"]],
  ["/journal", ["journal"]], ["/theses", ["thesis"]], ["/portfolio", ["portfolio"]], ["/watchlist", ["watchlist"]],
  ["/research", ["research"]], ["/research/companies", ["research", "companies"]],
  ["/research/industries", ["research", "industries"]], ["/research/economy", ["research", "economy"]],
  ["/research/economy/us", ["research", "economy-us"]], ["/research/economy/US", ["research", "economy-us"]],
  ["/learn", ["learn"]], ["/learn/catalog", ["learn", "catalog"]], ["/learn/glossary", ["learn", "glossary"]],
]);
const companyTabs = new Map([
  ["", "company"], ["business", "business"], ["financials", "financial-statements"],
  ["financials/full", "financial-statements"], ["valuation", "valuation"], ["research", "research"],
  ["thesis", "thesis"],
]);
const ratios = new Map([
  ["P/E ratio", "pe-ratio"], ["PEG ratio", "peg-ratio"], ["Current ratio", "current-ratio"],
  ["Operating margin", "operating-margin"], ["Net margin", "net-margin"], ["Gross margin", "gross-margin"],
  ["FCF margin", "fcf-margin"], ["Debt / equity", "debt-equity"], ["ROE", "roe"], ["Return on equity (ROE)", "roe"],
]);

// Only send identifiers. Spring independently resolves the current user's access and the listing.
export function platformContextFor(pathname: string, ratioLabel?: string): PlatformContext | undefined {
  const workspace = workspaceRoutes.get(pathname);
  if (workspace) {
    const [section, resourceId] = workspace;
    return { section, resourceType: "workspace", ...(resourceId && { resourceId }) };
  }
  const company = /^\/company\/([A-Za-z0-9][A-Za-z0-9.-]{0,19})(?:\/(.+))?$/.exec(pathname);
  if (company) {
    const symbol = company[1].toUpperCase();
    const section = companyTabs.get(company[2] ?? "");
    if (!section) return;
    if (section === "thesis") return { section, resourceType: "draft", symbol };
    const resourceId = ratioLabel && ["company", "financial-statements", "valuation"].includes(section)
      ? ratios.get(ratioLabel) : undefined;
    return { section, resourceType: "listing", symbol, ...(resourceId && { resourceId }) };
  }
  const parts = pathname.split("/");
  if (parts[0] !== "" || parts[1] !== "learn" || !parts.slice(2).every(part => slug.test(part))) return;
  const resourceId = parts.at(-1)!;
  if (parts.length === 4 && parts[2] === "catalog") return { section: "learn", resourceType: "subject", resourceId };
  if ((parts.length === 4 || parts.length === 5) && !["catalog", "case", "glossary"].includes(parts[2])) {
    return { section: "learn", resourceType: parts.length === 4 ? "module" : "lesson", resourceId };
  }
}

export function contextLabel({ section, resourceId, symbol }: PlatformContext): string {
  const detail = resourceId && (Array.from(ratios).find(([, id]) => symbol && id === resourceId)?.[0]
    ?? (resourceId === "economy-us" ? "US economy" : resourceId.replaceAll("-", " ")));
  const title = section === "thesis" && !symbol ? "Theses" : section.replaceAll("-", " ");
  return [symbol, title.charAt(0).toUpperCase() + title.slice(1), detail].filter(Boolean).join(" · ");
}

// Session storage is optional and editable. Never forward a deserialized object wholesale.
export function readPlatformContext(input: unknown): PlatformContext | undefined {
  if (!input || typeof input !== "object") return;
  const { section, resourceType, resourceId, symbol } = input as PlatformContext;
  if (resourceId !== undefined && (typeof resourceId !== "string" || !slug.test(resourceId))) return;
  if (resourceType === "workspace" && symbol === undefined) {
    for (const [path, [id, resource]] of workspaceRoutes) {
      if (id === section && resource === resourceId) return platformContextFor(path);
    }
  }
  if (section === "learn" && symbol === undefined && resourceId && ["subject", "module", "lesson"].includes(resourceType)) {
    return { section, resourceType, resourceId };
  }
  if (typeof symbol !== "string" || !symbolPattern.test(symbol)) return;
  for (const [tab, id] of companyTabs) {
    if (section !== id) continue;
    const label = Array.from(ratios).find(([, key]) => key === resourceId)?.[0];
    const page = platformContextFor(`/company/${symbol}${tab ? "/" + tab : ""}`, label);
    if (page?.resourceType === resourceType && page?.resourceId === resourceId) return page;
  }
}

const handoffLifetime = 60_000;
export const contextLifetime = 2 * 60 * 60 * 1000;
let memoryHandoff: { userId: number; raw: string } | undefined;

export function stagePlatformQuestion(userId: number, draft: string, context?: PlatformContext) {
  const raw = JSON.stringify({ draft, context, expires: Date.now() + handoffLifetime });
  memoryHandoff = undefined;
  try {
    sessionStorage.setItem(`sapio.handoff.${userId}`, raw);
  } catch {
    // Next.js client navigation can still transfer the page when storage is denied.
    memoryHandoff = { userId, raw };
  }
}

function validExpiry(expires: unknown, lifetime: number): expires is number {
  const now = Date.now();
  return typeof expires === "number" && expires > now && expires <= now + lifetime;
}

export function takePlatformQuestion(userId: number): { draft: string; context?: PlatformContext } | undefined {
  const key = `sapio.handoff.${userId}`;
  let raw = memoryHandoff?.userId === userId ? memoryHandoff.raw : null;
  if (raw) memoryHandoff = undefined;
  try {
    raw ??= sessionStorage.getItem(key);
    sessionStorage.removeItem(key);
  } catch {
    // Fall through to the one-shot in-memory transfer.
  }
  if (!raw) return;
  try {
    const value = JSON.parse(raw);
    if (typeof value.draft === "string" && value.draft.length <= 8000 && !value.draft.includes("\0")
        && validExpiry(value.expires, handoffLifetime)) {
      return { draft: value.draft, context: readPlatformContext(value.context) };
    }
  } catch {
    // Ignore a malformed handoff.
  }
}

function contextKey(userId: number, conversationId: string) {
  return `sapio.context.${userId}.${conversationId}`;
}

export function rememberConversationContext(userId: number, conversationId: string, context: PlatformContext,
                                             expires = Date.now() + contextLifetime) {
  try {
    sessionStorage.setItem(contextKey(userId, conversationId), JSON.stringify({ context, expires }));
  } catch {
    // The conversation remains usable when session storage is denied.
  }
}

export function readConversationReference(userId: number, conversationId: string): PageReference | undefined {
  try {
    const key = contextKey(userId, conversationId);
    const raw = sessionStorage.getItem(key);
    if (!raw) return;
    const value = JSON.parse(raw);
    const context = readPlatformContext(value.context);
    if (context && validExpiry(value.expires, contextLifetime)) return { context, expires: value.expires };
  } catch {
    // Ignore a malformed or inaccessible reference.
  }
  forgetConversationContext(userId, conversationId);
}

export function readConversationContext(userId: number, conversationId: string): PlatformContext | undefined {
  return readConversationReference(userId, conversationId)?.context;
}

export function forgetConversationContext(userId: number, conversationId: string) {
  try {
    sessionStorage.removeItem(contextKey(userId, conversationId));
  } catch {
    // Storage is optional.
  }
}
