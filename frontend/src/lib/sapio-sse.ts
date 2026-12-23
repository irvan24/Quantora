export type PlatformComponent = {
  type: "learning_card" | "feature_card" | "company_card" | "suggested_action";
  resourceId: string;
};

export function platformComponents(value: unknown): PlatformComponent[] {
  if (!Array.isArray(value)) return [];
  const cards = new Map<string, PlatformComponent>();
  for (const candidate of value.slice(0, 8)) {
    if (!candidate || typeof candidate !== "object") continue;
    const { type, resourceId } = candidate;
    if (typeof resourceId !== "string" || !/^[a-zA-Z0-9][a-zA-Z0-9:.-]{0,122}$/.test(resourceId)) continue;
    const valid =
      (type === "learning_card" && /^learn(?:-catalog|:[a-z0-9][a-z0-9-]{0,80})?$/.test(resourceId)) ||
      (type === "feature_card" && /^conversation:[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(resourceId)) ||
      (type === "feature_card" && ["thesis-health", "glossary", "research", "thesis", "sapio", "watchlist", "portfolio", "plan", "journal", "settings"].includes(resourceId)) ||
      (type === "company_card" && /^company:[A-Z0-9][A-Z0-9.-]{0,19}$/.test(resourceId)) ||
      (type === "suggested_action" && /^(?:financial-statements|valuation|business|write-thesis):[A-Z0-9][A-Z0-9.-]{0,19}$/.test(resourceId));
    if (!valid) continue;
    cards.set(resourceId, { type, resourceId });
    if (cards.size === 3) break;
  }
  return [...cards.values()];
}

export type CitationFiling = {
  cik: string; accession: string; form: string; filingDate: string; taxonomy: string; concept: string;
  unit: string; url: string; periodStart?: string; periodEnd: string;
};

export type CitationObservation = {
  symbol?: string; metric?: string; reportingPeriod?: string; observationDate?: string;
  currency?: string; unit?: string; methodology?: string; filings?: CitationFiling[];
};

export type CitationPassage = {
  evidenceId: string; chunkId: string; documentVersion: string; section?: string; page?: number;
};

export type SapioCitation = {
  number: number; sourceId: string; sourceName: string; type: string; provider: string;
  title: string; url?: string; publicationDate?: string; retrievedAt?: string;
  originalPublisher?: string; documentIdentifier?: string; observations?: CitationObservation[]; passages?: CitationPassage[];
};

function citationText(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0 && value.length <= 384;
}

export function safeCitationUrl(value: unknown): string | undefined {
  if (!citationText(value)) return;
  if (!/^https:\/\/(?:[a-z0-9-]+\.)+[a-z][a-z0-9-]*(?:\/[a-zA-Z0-9/_.~+-]*)?(?:\?[a-zA-Z0-9&=_.-]+)?$/.test(value)) return;
  try {
    const url = new URL(value);
    if (url.search && (url.hostname !== "fred.stlouisfed.org" || !/^\/series\/[a-zA-Z0-9_.-]+$/.test(url.pathname)
        || url.search.slice(1).split("&").some((part) => !/^(?:cosd|coed|fq|units)=[a-zA-Z0-9._-]{1,48}$/.test(part)))) return;
    if (url.protocol === "https:" && !url.username && !url.password && !url.port) return url.href;
  } catch {
    return;
  }
}

function secCitationFiling(value: unknown, currency?: string): CitationFiling | undefined {
  if (!value || typeof value !== "object") return;
  const row = value as Record<string, unknown>;
  const { cik, accession, form, filingDate, taxonomy, concept, unit, periodStart, periodEnd } = row;
  const date = /^[0-9]{4}-[0-9]{2}-[0-9]{2}$/;
  if (!citationText(cik) || !/^[0-9]{10}$/.test(cik) || Number(cik) === 0 ||
      !citationText(accession) || !/^[0-9]{10}-[0-9]{2}-[0-9]{6}$/.test(accession) ||
      !citationText(form) || !/^10-[KQ](?:\/A)?$/.test(form) || taxonomy !== "us-gaap" ||
      !citationText(concept) || !/^[A-Za-z][A-Za-z0-9]{0,255}$/.test(concept) ||
      !citationText(unit) || !/^[A-Z]{3}$/.test(unit) || unit !== currency ||
      !citationText(filingDate) || !date.test(filingDate) || !citationText(periodEnd) || !date.test(periodEnd) ||
      (periodStart !== undefined && (!citationText(periodStart) || !date.test(periodStart) || periodStart > periodEnd)) ||
      periodEnd > filingDate) return;
  const url = safeCitationUrl(row.url);
  const prefix = `https://www.sec.gov/Archives/edgar/data/${Number(cik)}/${accession.replaceAll("-", "")}/`;
  if (!url || !url.startsWith(prefix) || !/^[A-Za-z0-9._-]+\.html?$/.test(url.slice(prefix.length))) return;
  return { cik, accession, form, filingDate, taxonomy, concept, unit, periodEnd, url,
    periodStart: typeof periodStart === "string" ? periodStart : undefined };
}

export function sapioCitations(value: unknown): SapioCitation[] {
  if (!Array.isArray(value) || value.length > 15) return [];
  const citations: SapioCitation[] = [];
  for (const entry of value) {
    if (!entry || typeof entry !== "object" || entry.number !== citations.length + 1
        || !citationText(entry.sourceId) || !/^[a-z][a-z0-9-]{0,62}$/.test(entry.sourceId)
        || !citationText(entry.sourceName) || !citationText(entry.title) || !citationText(entry.provider)
        || !["web_publication", "sec_filing_document", "sec_filing_attachment", "financial_data", "indexed_document"].includes(entry.type)) return [];
    const url = safeCitationUrl(entry.url);
    const indexed = entry.type === "indexed_document";
    const learnWithoutUrl = indexed && entry.sourceId === "sapios-learn" && entry.url == null;
    const financial = entry.type === "financial_data";
    const sec = financial && entry.sourceId === "sec-edgar" && entry.provider === "SEC_EDGAR";
    if (financial ? (sec ? !url : entry.sourceId !== "fmp" || entry.url != null) : !url && !learnWithoutUrl) return [];
    const citation: SapioCitation = {
      number: entry.number, sourceId: entry.sourceId, sourceName: entry.sourceName, title: entry.title,
      provider: entry.provider, type: entry.type, url,
    };
    for (const key of ["publicationDate", "retrievedAt", "originalPublisher", "documentIdentifier"] as const) {
      if (citationText(entry[key])) citation[key] = entry[key];
    }
    if (financial && Array.isArray(entry.observations)) {
      citation.observations = [];
      for (const row of entry.observations.slice(0, 15)) {
        if (!row || typeof row !== "object") {
          if (sec) return [];
          continue;
        }
        const values = row as Record<string, unknown>;
        const observation: CitationObservation = {};
        for (const key of ["symbol", "metric", "reportingPeriod", "observationDate", "currency", "unit", "methodology"] as const) {
          const field = values[key];
          if (citationText(field)) observation[key] = field;
        }
        if (sec) {
          if (!Array.isArray(values.filings) || !values.filings.length || values.filings.length > 4) return [];
          const filings: CitationFiling[] = [];
          for (const item of values.filings) {
            const filing = secCitationFiling(item, observation.currency);
            if (!filing) return [];
            filings.push(filing);
          }
          if (!filings.some((filing) => filing.url === url && filing.accession === citation.documentIdentifier &&
              filing.filingDate === citation.publicationDate)) return [];
          observation.filings = filings;
        }
        citation.observations.push(observation);
      }
    }
    if (sec && (!citation.observations?.length || entry.observations.length > 15)) return [];
    const filingDoc = entry.type === "sec_filing_document" || entry.type === "sec_filing_attachment";
    if (indexed || (filingDoc && Array.isArray(entry.passages))) {
      const digest = /^[a-f0-9]{64}$/;
      if (indexed && (!citation.documentIdentifier || !digest.test(citation.documentIdentifier)
          || !Array.isArray(entry.passages) || entry.passages.length < 1 || entry.passages.length > 15)) return [];
      if (!Array.isArray(entry.passages) || entry.passages.length < 1 || entry.passages.length > 15) return [];
      const passages: CitationPassage[] = [];
      const seen = new Set<string>();
      const evidenceIdPattern = indexed ? /^doc-[a-f0-9]{64}$/ : /^(?:doc-|sec-edgar:)[a-f0-9]{64}$/;
      for (const row of entry.passages) {
        if (!row || typeof row.evidenceId !== "string" || !evidenceIdPattern.test(row.evidenceId)
            || typeof row.chunkId !== "string" || !digest.test(row.chunkId)
            || typeof row.documentVersion !== "string" || !digest.test(row.documentVersion)
            || (passages.length > 0 && passages[0].documentVersion !== row.documentVersion)
            || seen.has(row.evidenceId)
            || (row.section !== undefined && !citationText(row.section))
            || (row.page !== undefined && (!Number.isInteger(row.page) || row.page < 1 || row.page > 2147483647))) return [];
        const { evidenceId, chunkId, documentVersion, section, page } = row;
        seen.add(evidenceId);
        passages.push({ evidenceId, chunkId, documentVersion, section, page });
      }
      citation.passages = passages;
    }
    citations.push(citation);
  }
  return citations;
}

const sapioActivities = ["documents", "web", "financial_data", "calculation", "learning_resources", "writing"] as const;
export type SapioActivity = typeof sapioActivities[number];

export function sapioActivityList(value: unknown): SapioActivity[] {
  return Array.isArray(value) ? value.slice(-6).filter((stage): stage is SapioActivity =>
    sapioActivities.some((allowed) => allowed === stage)) : [];
}

const sapioToolNames = [
  "inspect_filing", "search_documents", "search_company", "get_company_profile",
  "get_financial_statements", "inspect_fiscal_years", "inspect_business",
  "search_learn", "read_learn", "show_learn_resources", "web_search", "web_extract",
  "calculate_percentage_growth", "calculate_percentage_change", "calculate_compound_growth",
  "calculate_cagr", "calculate_roi", "calculate_difference",
] as const;
export type SapioToolName = typeof sapioToolNames[number];
export type SapioToolStatus = "running" | "ok" | "error";
export type SapioTool = { name: SapioToolName; status: SapioToolStatus };

function sapioToolName(value: unknown): value is SapioToolName {
  return sapioToolNames.some((name) => name === value);
}

export function sapioToolList(value: unknown, live = false): SapioTool[] {
  if (!Array.isArray(value)) return [];
  const tools: SapioTool[] = [];
  for (const entry of value.slice(0, 12)) {
    if (!entry || typeof entry !== "object" || Object.keys(entry).length !== 2) return [];
    const { name, status } = entry as { name?: unknown; status?: unknown };
    if (!sapioToolName(name) || (status !== "ok" && status !== "error" && !(live && status === "running"))) return [];
    tools.push({ name, status });
  }
  return tools;
}

export function mergeSapioTool(tools: SapioTool[], next: SapioTool): SapioTool[] {
  if (next.status === "running") return [...tools.slice(-11), next];
  const index = tools.findLastIndex((item) => item.name === next.name && item.status === "running");
  if (index < 0) return [...tools.slice(-11), next];
  return tools.map((item, current) => current === index ? next : item);
}

export type SapioEvent =
  | { type: "accepted"; conversationId: string; userMessageId: string; clientMessageId: string; title: string }
  | { type: "activity"; stage: SapioActivity }
  | { type: "tool"; name: SapioToolName; status: SapioToolStatus }
  | { type: "delta"; text: string }
  | { type: "done"; conversationId: string; assistantMessageId: string; replayed: boolean; contextStatus?: "validated" | "unavailable"; activity?: SapioActivity[]; tools?: SapioTool[]; components?: PlatformComponent[]; citations?: SapioCitation[]; evidenceCount?: number; evidenceDocuments?: number }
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
    case "activity":
      if (sapioActivities.some((stage) => stage === data.stage)) {
        return { type: name, stage: data.stage as SapioActivity };
      }
      break;
    case "tool":
      if (sapioToolName(data.name) && (data.status === "running" || data.status === "ok" || data.status === "error")
          && Object.keys(data).length === 2) {
        return { type: name, name: data.name, status: data.status };
      }
      break;
    case "delta":
      if (typeof data.text === "string") return { type: name, text: data.text };
      break;
    case "done":
      if (isUuid(data.conversationId) && isUuid(data.assistantMessageId) && typeof data.replayed === "boolean") {
        const components = platformComponents(data.components);
        const citations = sapioCitations(data.citations);
        const activity = sapioActivityList(data.activity);
        const tools = sapioToolList(data.tools);
        return { type: name, conversationId: data.conversationId, assistantMessageId: data.assistantMessageId,
          replayed: data.replayed,
          ...(data.contextStatus === "validated" || data.contextStatus === "unavailable" ? { contextStatus: data.contextStatus } : {}),
          ...(activity.length ? { activity } : {}), ...(tools.length ? { tools } : {}),
          ...(components.length ? { components } : {}), ...(citations.length ? { citations } : {}),
          ...(typeof data.evidenceCount === "number" ? { evidenceCount: data.evidenceCount } : {}),
          ...(typeof data.evidenceDocuments === "number" ? { evidenceDocuments: data.evidenceDocuments } : {}) };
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

export async function* readSseFrames(stream: ReadableStream<Uint8Array>): AsyncGenerator<{ name: string; data: string[]; id?: string }> {
  const reader = stream.getReader();
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let buffer = "";
  let name = "";
  let data: string[] = [];
  let frameLength = 0;
  let id: string | undefined;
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
            yield { name, data, id };
          }
          name = "";
          data = [];
          id = undefined;
          frameLength = 0;
        } else {
          const colon = line.indexOf(":");
          const field = colon < 0 ? line : line.slice(0, colon);
          const value = colon < 0 ? "" : line.slice(colon + 1).replace(/^ /, "");
          if (field === "event") name = value;
          if (field === "data") data.push(value);
          if (field === "id") id = value;
        }
      }
      buffer = buffer.slice(start);
      if (buffer.length + frameLength > MAX_FRAME || (chunk.done && (buffer || data.length || name))) {
        throw new IncompleteStreamError();
      }
      if (chunk.done) return;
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

export async function* readSapioEvents(stream: ReadableStream<Uint8Array>): AsyncGenerator<SapioEvent> {
  let accepted: Extract<SapioEvent, { type: "accepted" }> | undefined;
  for await (const frame of readSseFrames(stream)) {
    const event = decodeEvent(frame.name, frame.data);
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
  throw new IncompleteStreamError();
}
