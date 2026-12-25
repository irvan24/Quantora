import type { PlatformComponent, SapioActivity, SapioCitation, SapioTool } from "@/lib/sapio-sse";

export type DisplayMessage = {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  sequenceNumber?: number;
  clientMessageId?: string | null;
  pending?: boolean;
  activity?: SapioActivity[];
  tools?: SapioTool[];
  components?: PlatformComponent[];
  citations?: SapioCitation[];
  evidenceCount?: number;
  evidenceDocuments?: number;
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
  if (path === "/" || path === "/sapio-ai") return null;
  if (path.startsWith("/sapio-ai/")) return path.slice("/sapio-ai/".length);
  return undefined;
}

export function httpFailure(status: number, french = false) {
  if (french) {
    switch (status) {
      case 400: case 413: return { detail: "Vérifie le format et la longueur du message.", retryable: false };
      case 401: return { detail: "Ta session a expiré. Recharge la page pour continuer.", retryable: false };
      case 404: return { detail: "Cette conversation n’est plus disponible.", retryable: false };
      case 409: return { detail: "Une réponse est en cours ou un envoi est en conflit. Patiente un instant puis réessaie.", retryable: true };
      case 429: return { detail: "La limite d’utilisation est atteinte. Réessaie plus tard.", retryable: true };
      default: return { detail: "L’envoi n’a pas pu être confirmé. Réessaie pour vérifier son état.", retryable: true };
    }
  }
  switch (status) {
    case 400: case 413: return { detail: "Check that the message is valid and within the length limit.", retryable: false };
    case 401: return { detail: "Your session expired. Reload the page to continue.", retryable: false };
    case 404: return { detail: "This conversation is no longer available.", retryable: false };
    case 409: return { detail: "This conversation has a generation in progress or a conflicting submission. Wait a moment and retry.", retryable: true };
    case 429: return { detail: "The usage limit is reached. Try again later.", retryable: true };
    default: return { detail: "The message could not be confirmed. Retry to check its status.", retryable: true };
  }
}

export function frenchChat(content: string, history: DisplayMessage[]): boolean {
  const turns = [content, ...history.filter((message) => message.role === "USER").map((message) => message.content).reverse()];
  for (const turn of turns) {
    const words = turn.toLowerCase().match(/\p{L}+/gu) ?? [];
    const french = words.filter((word) => /[àâçéèêëîïôùûüœ]|^(bonjour|salut|je|tu|vous|mon|quel|quelle|combien|donne|explique|calcule|avec|les|une|est|dans|cours|pour)$/.test(word)).length;
    const english = words.filter((word) => /^(hi|hello|i|you|your|what|when|where|which|how|the|a|an|is|are|can|explain|calculate|define|price|year|with)$/.test(word)).length;
    if (french !== english) return french > english;
  }
  return false;
}

const frenchStreamErrors: Record<string, string> = {
  AI_SERVICE_UNAVAILABLE: "Le service Sapio AI est temporairement indisponible.",
  CONTEXT_BUDGET_EXCEEDED: "Le message est trop long. Raccourcis-le et réessaie.",
  GENERATION_TIMEOUT: "La réponse a pris trop de temps.",
  UPSTREAM_ERROR: "Sapio AI n’a pas pu générer de réponse.",
  INVALID_UPSTREAM_RESPONSE: "Sapio AI a renvoyé une réponse invalide.",
  PERSISTENCE_FAILED: "La réponse n’a pas pu être enregistrée.",
  INTERNAL_ERROR: "La réponse n’a pas pu être générée.",
};

export function streamFailureDetail(code: string, detail: string, french: boolean) {
  return french && Object.hasOwn(frenchStreamErrors, code) ? frenchStreamErrors[code] : detail;
}
