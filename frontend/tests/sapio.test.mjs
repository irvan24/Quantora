import assert from "node:assert/strict";
import test from "node:test";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import Markdown from "react-markdown";
import { IncompleteStreamError, readSapioEvents } from "../src/lib/sapio-sse.ts";
import { canSend, frenchChat, httpFailure, mergeMessages, sapioScope, streamFailureDetail } from "../src/lib/sapio-state.ts";
import { normalizeSapioMarkdown, sapioMarkdownOptions } from "../src/lib/sapio-markdown.ts";

import { forgetConversationContext, readConversationContext, rememberConversationContext } from "../src/lib/sapio-platform.ts";

const conversationId = "16d95365-e89f-4e15-95f5-a92ec938391f";
const userMessageId = "16d95365-e89f-4e15-95f5-a92ec938392f";
const clientMessageId = "16d95365-e89f-4e15-95f5-a92ec938393f";
const assistantMessageId = "16d95365-e89f-4e15-95f5-a92ec938394f";
const accepted = { conversationId, userMessageId, clientMessageId, title: "Synthèse" };
const done = { conversationId, assistantMessageId, replayed: false };
const encode = (text) => new TextEncoder().encode(text);
const frame = (type, data) => `event: ${type}\ndata: ${JSON.stringify(data)}\n\n`;

function body(bytesChunks) {
  return new ReadableStream({
    start(controller) {
      for (const bytes of bytesChunks) controller.enqueue(bytes);
      controller.close();
    },
  });
}

async function collect(stream) {
  const values = [];
  for await (const event of readSapioEvents(stream)) values.push(event);
  return values;
}

test("streams public activity separately from the answer and rejects unrecognized stages", async () => {
  const beginning = frame("accepted", accepted);
  const end = frame("delta", { text: "Answer" }) + frame("done", done);
  const events = await collect(body([encode(beginning + frame("activity", { stage: "documents" }) + end)]));
  assert.deepEqual(events.slice(1).map((event) => event.type), ["activity", "delta", "done"]);
  assert.deepEqual(events[1], { type: "activity", stage: "documents" });
  await assert.rejects(collect(body([encode(beginning + frame("activity", { stage: "internal_reasoning" }) + end)])),
    IncompleteStreamError);
});

test("streams public tool progress and keeps completed tools on done", async () => {
  const beginning = frame("accepted", accepted);
  const tools = [{ name: "inspect_filing", status: "ok" }, { name: "get_financial_statements", status: "error" }];
  const events = await collect(body([encode(beginning
    + frame("tool", { name: "inspect_filing", status: "running" })
    + frame("tool", { name: "inspect_filing", status: "ok" })
    + frame("delta", { text: "Answer" })
    + frame("done", { ...done, tools }))]));
  assert.deepEqual(events.slice(1).map((event) => event.type), ["tool", "tool", "delta", "done"]);
  assert.deepEqual(events[1], { type: "tool", name: "inspect_filing", status: "running" });
  assert.deepEqual(events.at(-1).tools, tools);
  await assert.rejects(collect(body([encode(beginning + frame("tool", { name: "inspect_filing", status: "ok", excerpt: "secret" })
    + frame("delta", { text: "Answer" }) + frame("done", done))])), IncompleteStreamError);
  await assert.rejects(collect(body([encode(beginning + frame("tool", { name: "internal_reason", status: "ok" })
    + frame("delta", { text: "Answer" }) + frame("done", done))])), IncompleteStreamError);
  const leaked = await collect(body([encode(beginning + frame("delta", { text: "Answer" })
    + frame("done", { ...done, tools: [{ name: "inspect_filing", status: "ok", excerpt: "secret" }] }))]));
  assert.equal(leaked.at(-1).tools, undefined);
});

test("decodes UTF-8 and CRLF split byte by byte, including comments and multiline data", async () => {
  const text = frame("accepted", accepted)
    + ': keepalive\n\nevent: delta\ndata: {\ndata: "text":"café 🟢"}\n\n' + frame("done", done);
  const bytes = encode(text.replaceAll("\n", "\r\n"));
  const events = await collect(body(Array.from(bytes, (byte) => Uint8Array.of(byte))));
  assert.deepEqual(events, [
    { type: "accepted", ...accepted }, { type: "delta", text: "café 🟢" }, { type: "done", ...done },
  ]);
});

test("yields before the response is closed and cancels the reader when the caller leaves", async () => {
  let canceled = false;
  const stream = new ReadableStream({
    start(controller) { controller.enqueue(encode(frame("accepted", accepted) + frame("delta", { text: "first" }))); },
    cancel() { canceled = true; },
  });
  const reader = readSapioEvents(stream);
  assert.equal((await reader.next()).value.type, "accepted");
  assert.deepEqual((await reader.next()).value, { type: "delta", text: "first" });
  await reader.return();
  assert.equal(canceled, true);
  assert.equal(stream.locked, false);
});

test("recognizes terminal errors and completed replays without deltas", async () => {
  const error = { code: "GENERATION_TIMEOUT", detail: "Please retry.", retryable: true };
  for (const terminal of [{ type: "error", ...error }, { type: "done", ...done, replayed: true }]) {
    const { type, ...data } = terminal;
    const values = await collect(body([encode(frame("accepted", accepted) + frame(type, data))]));
    assert.deepEqual(values, [{ type: "accepted", ...accepted }, terminal]);
  }
});

test("rejects malformed, prematurely terminated and cross-conversation streams", async () => {
  for (const text of [
    frame("accepted", accepted), frame("delta", { text: "unexpected" }),
    frame("accepted", accepted) + "event: delta\ndata: {broken}\n\n",
    frame("accepted", accepted) + frame("done", { ...done, conversationId: userMessageId }),
    frame("accepted", accepted) + frame("done", done).slice(0, -2),
  ]) {
    const bytes = body([encode(text)]);
    await assert.rejects(collect(bytes), IncompleteStreamError);
    assert.equal(bytes.locked, false);
  }
});

test("reconciles an optimistic user message and avoids duplicates after reload", () => {
  const local = { id: clientMessageId, clientMessageId, content: "Question", role: "USER", pending: true };
  const saved = { ...local, id: userMessageId, sequenceNumber: 8, pending: false };
  const answer = { id: assistantMessageId, sequenceNumber: 9, role: "ASSISTANT", content: "Response" };
  const merged = mergeMessages([local], [answer, saved]);
  assert.deepEqual(merged, [saved, answer]);
  assert.deepEqual(mergeMessages(merged, [saved, answer]), [saved, answer]);
});

test("validates composer input, route scope and safe HTTP recovery", () => {
  assert.equal(canSend(" \t\n "), false);
  assert.equal(canSend("x".repeat(8000)), true);
  assert.equal(canSend("🟢".repeat(4001)), false);
  assert.equal(canSend("foo\0bar"), false);
  assert.equal(sapioScope("/sapio-ai"), null);
  assert.equal(sapioScope(`/sapio-ai/${conversationId}`), conversationId);
  assert.equal(sapioScope("/home"), undefined);
  assert.equal(httpFailure(404).retryable, false);
  assert.equal(httpFailure(409).retryable, true);
});

test("restores collapsed markdown lists and renders headings, quotes and bold", () => {
  const collapsed = "Voici ce que je peux faire: **Expliquer** - Définir une notion. - Donner un exemple. **Analyser** - Lire un 10-K.";
  const restored = normalizeSapioMarkdown(collapsed);
  assert.match(restored, /\*\*Expliquer\*\*\n- Définir/);
  assert.match(restored, /\n- Donner un exemple/);
  assert.match(restored, /\n\n\*\*Analyser\*\*\n- Lire un 10-K/);
  const markup = renderToStaticMarkup(createElement(Markdown, sapioMarkdownOptions, restored
    + "\n\n## Suite\n\n> Citation utile\n\n| A | B |\n| - | - |\n| 1 | 2 |"));
  assert.match(markup, /<strong>Expliquer<\/strong>/);
  assert.match(markup, /<ul>/);
  assert.match(markup, /<li>Définir une notion\.<\/li>/);
  assert.match(markup, /<h2>Suite<\/h2>/);
  assert.match(markup, /<blockquote>/);
  assert.match(markup, /<table>/);
  assert.doesNotMatch(markup, /\*\*Expliquer\*\*| - Définir/);
});

test("renders tables and code but discards model HTML, remote images and unsafe links", () => {
  const content = "# Title\n\n| A | B |\n| - | - |\n| 1 | 2 |\n\n"
    + "```js\n<script>insideCode()</script>\n```\n\n"
    + '<script>bad()</script>\n\n[Bad](javascript:alert%281%29) [Good](https://example.test)\n\n![Tracker](https://example.test/i)';
  const markup = renderToStaticMarkup(createElement(Markdown, sapioMarkdownOptions, content));
  assert.match(markup, /<h1>Title<\/h1>/);
  assert.match(markup, /<table>/);
  assert.match(markup, /&lt;script&gt;insideCode/);
  assert.match(markup, /href="https:\/\/example\.test"/);
  assert.doesNotMatch(markup, /<script|javascript:|<img|bad\(\)/);
});

test("keeps typed platform components on done and drops unsafe identifiers", async () => {
  const valid = { type: "learning_card", resourceId: "learn:understanding-investing" };
  const events = await collect(body([encode(frame("accepted", accepted)
    + frame("done", { ...done, components: [
      valid, valid,
      { type: "feature_card", resourceId: "https://example.test" },
      { type: "company_card", resourceId: "research" },
    ] }))]));
  assert.deepEqual(events.at(-1), { type: "done", ...done, components: [valid] });
});

test("citations stay attached to the completed message across split SSE chunks", async () => {
  const citations = [{
    number: 1, sourceId: "sec-edgar", sourceName: "SEC EDGAR", type: "sec_filing_document",
    provider: "parallel", title: "<img src=x onerror=alert(1)>", url: "https://www.sec.gov/Archives/test.htm",
  }];
  const output = frame("accepted", accepted) + frame("delta", { text: "Fact. [1](#sapio-cite-1)" }) +
    frame("done", { ...done, citations });
  const result = await collect(body(Array.from(encode(output), (byte) => Uint8Array.of(byte))));
  assert.deepEqual(result.at(-1), { type: "done", ...done, citations });
  const unsafe = [{ ...citations[0], url: "https://www.sec.gov@evil.test" }];
  const rejected = await collect(body([encode(frame("accepted", accepted) + frame("done", { ...done, citations: unsafe }))]));
  assert.deepEqual(rejected.at(-1), { type: "done", ...done });
});

test("citations preserve approved FRED series filters and reject arbitrary query destinations", async () => {
  const { safeCitationUrl } = await import("../src/lib/sapio-sse.ts");
  const filtered = "https://fred.stlouisfed.org/series/GDP?units=pc1&cosd=2025-01-01";
  assert.equal(safeCitationUrl(filtered), filtered);
  assert.equal(safeCitationUrl("https://fred.stlouisfed.org/series/GDP?next=evil.test"), undefined);
  assert.equal(safeCitationUrl("https://www.sec.gov/Archives/test.htm?units=pc1"), undefined);
});

test("indexed document citations keep distinct cited passages through SSE", async () => {
  const passages = [
    { evidenceId: "doc-" + "a".repeat(64), chunkId: "b".repeat(64), documentVersion: "c".repeat(64),
      section: "Risk Factors", page: 7 },
    { evidenceId: "doc-" + "d".repeat(64), chunkId: "e".repeat(64), documentVersion: "c".repeat(64),
      section: "Business", page: 10 },
  ];
  const citation = {
    number: 1, sourceId: "sec-edgar", sourceName: "SEC EDGAR", type: "indexed_document",
    provider: "sapios-rag", title: "Annual report", url: "https://www.sec.gov/Archives/test.htm",
    documentIdentifier: "f".repeat(64), passages,
  };
  const decode = async (item) => (await collect(body([encode(
    frame("accepted", accepted) + frame("done", { ...done, citations: [item] })
  )]))).at(-1).citations;
  assert.deepEqual(await decode(citation), [citation]);
  assert.equal(await decode({ ...citation, passages: [passages[0], passages[0]] }), undefined);
  assert.equal(await decode({ ...citation, passages: [{ ...passages[0], page: 0 }] }), undefined);
});

test("conversation page context persists only for the accepting account and thread, until expiry", (t) => {
  const values = new Map();
  t.mock.method(Date, "now", () => now);
  let now = 100;
  const previous = Object.getOwnPropertyDescriptor(globalThis, "sessionStorage");
  Object.defineProperty(globalThis, "sessionStorage", { configurable: true, value: {
    getItem: (key) => values.get(key),
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key),
  } });
  t.after(() => previous ? Object.defineProperty(globalThis, "sessionStorage", previous) : delete globalThis.sessionStorage);
  const reference = { section: "financial-statements", resourceType: "listing", symbol: "AAPL" };
  rememberConversationContext(1, conversationId, reference);
  assert.deepEqual(readConversationContext(1, conversationId), reference);
  assert.equal(readConversationContext(2, conversationId), undefined);
  assert.equal(readConversationContext(1, assistantMessageId), undefined);
  now += 2 * 60 * 60 * 1000;
  assert.equal(readConversationContext(1, conversationId), undefined);
  assert.equal(values.size, 0);
  rememberConversationContext(1, conversationId, reference);
  forgetConversationContext(1, conversationId);
  assert.equal(readConversationContext(1, conversationId), undefined);
});

test("conversation errors use the language of the current request or recent user history", () => {
  const history = [{ role: "USER", content: "Donne le cours actuel d’Apple." }];
  assert.equal(frenchChat("AAPL ?", history), true);
  assert.equal(frenchChat("What is a bond?", history), false);
  assert.equal(streamFailureDetail("GENERATION_TIMEOUT", "Timeout", true), "La réponse a pris trop de temps.");
  assert.equal(streamFailureDetail("GENERATION_TIMEOUT", "Timeout", false), "Timeout");
  assert.equal(httpFailure(409, true).retryable, true);
});

test("SSE distinguishes verified and unavailable page references, ignoring unrecognized statuses", async () => {
  for (const status of ["validated", "unavailable", "unknown", null]) {
    const events = await collect(body([encode(frame("accepted", accepted) + frame("delta", { text: "Answer" })
      + frame("done", { ...done, contextStatus: status }))]));
    assert.equal(events.at(-1).contextStatus, ["validated", "unavailable"].includes(status) ? status : undefined);
  }
});
