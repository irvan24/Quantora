import assert from "node:assert/strict";
import test from "node:test";
import {
  contextLabel, contextLifetime, platformContextFor, readConversationReference, readPlatformContext,
  rememberConversationContext, stagePlatformQuestion, takePlatformQuestion,
} from "../src/lib/sapio-platform.ts";
import { platformComponents } from "../src/lib/sapio-sse.ts";

function storage(t, blocked = false) {
  const values = new Map();
  const original = Object.getOwnPropertyDescriptor(globalThis, "sessionStorage");
  Object.defineProperty(globalThis, "sessionStorage", {
    configurable: true,
    get() {
      if (blocked) throw new Error("blocked");
      return {
        getItem: key => values.get(key),
        setItem: (key, value) => values.set(key, value),
        removeItem: key => values.delete(key),
      };
    },
  });
  t.after(() => original ? Object.defineProperty(globalThis, "sessionStorage", original) : delete globalThis.sessionStorage);
  return values;
}

test("all supported company tabs carry the current ticker and an optional metric only when selected", () => {
  for (const [tab, section] of [
    ["", "company"], ["/business", "business"], ["/research", "research"],
    ["/financials", "financial-statements"], ["/financials/full", "financial-statements"], ["/valuation", "valuation"],
  ]) {
    const page = platformContextFor("/company/brk.b" + tab);
    assert.deepEqual(page, { section, resourceType: "listing", symbol: "BRK.B" });
    assert.deepEqual(readPlatformContext(page), page);
  }
  assert.deepEqual(platformContextFor("/company/AAPL/thesis", "Net margin"),
    { section: "thesis", resourceType: "draft", symbol: "AAPL" });
  assert.equal(platformContextFor("/company/AAPL/business", "Net margin").resourceId, undefined);
  const ratio = platformContextFor("/company/MSFT/financials/full", "Current ratio");
  assert.deepEqual(ratio, { section: "financial-statements", resourceType: "listing", symbol: "MSFT", resourceId: "current-ratio" });
  assert.equal(contextLabel(ratio), "MSFT · Financial statements · Current ratio");
  assert.equal(platformContextFor("/company/MSFT/valuation", "PEG ratio").resourceId, "peg-ratio");
  assert.equal(platformContextFor("/company/MSFT/valuation", "untrusted").resourceId, undefined);
});

test("workspace hints are independent of page data, and Studio case routes are not modules", () => {
  for (const [path, resourceType, resourceId] of [
    ["/learn", "workspace"], ["/learn/glossary", "workspace", "glossary"],
    ["/learn/catalog/valuation", "subject", "valuation"],
    ["/learn/valuation/relative-valuation", "module", "relative-valuation"],
    ["/learn/valuation/relative-valuation/price-to-earnings-ratio", "lesson", "price-to-earnings-ratio"],
    ["/research", "workspace"], ["/research/companies", "workspace", "companies"],
    ["/research/industries", "workspace", "industries"], ["/research/economy/US", "workspace", "economy-us"],
    ["/home", "workspace"], ["/theses", "workspace"], ["/plan/edit", "workspace"], ["/settings", "workspace"],
    ["/portfolio", "workspace"], ["/journal", "workspace"], ["/watchlist", "workspace"],
  ]) {
    const page = platformContextFor(path);
    assert.equal(page.resourceType, resourceType);
    assert.equal(page.resourceId, resourceId);
    assert.deepEqual(readPlatformContext(page), page);
  }
  for (const path of ["/company/", "/company/AAPL/unknown", "/company/%0a", "/company/BTC/USD",
    "/learn/case/nova", "/learn//module", "/learn/../lesson", "/sapio-ai", "/research/economy/FR"]) {
    assert.equal(platformContextFor(path), undefined);
  }
});

test("a later navigation replaces the old page, the transfer is scoped, consumed once and expires in a minute", t => {
  storage(t);
  let now = 100;
  t.mock.method(Date, "now", () => now);
  const apple = platformContextFor("/company/AAPL");
  const microsoft = platformContextFor("/company/MSFT", "ROE");
  stagePlatformQuestion(1, "This company?", apple);
  stagePlatformQuestion(1, "This ratio?", microsoft);
  assert.equal(takePlatformQuestion(2), undefined);
  assert.deepEqual(takePlatformQuestion(1), { draft: "This ratio?", context: microsoft });
  assert.equal(takePlatformQuestion(1), undefined);
  stagePlatformQuestion(1, "Old draft", apple);
  now += 60_000;
  assert.equal(takePlatformQuestion(1), undefined);
});

test("storage denial preserves one same-account handoff, but never persists context", t => {
  storage(t, true);
  const context = platformContextFor("/company/MSFT");
  stagePlatformQuestion(1, "", context);
  assert.equal(takePlatformQuestion(2), undefined);
  assert.deepEqual(takePlatformQuestion(1), { draft: "", context });
  assert.equal(takePlatformQuestion(1), undefined);
  rememberConversationContext(1, "test", context);
  assert.equal(readConversationReference(1, "test"), undefined);
});

test("discard unsupported context and excessive lifetimes, strip extra fields, and keep the original deadline", t => {
  const values = storage(t);
  let now = 100;
  t.mock.method(Date, "now", () => now);
  const page = platformContextFor("/company/AAPL", "Operating margin");
  assert.deepEqual(readPlatformContext({ ...page, userId: 3, text: "hidden", value: 7 }), page);
  for (const changed of [{ section: "thesis" }, { symbol: "invalid symbol" }, { resourceId: "foreign-id" },
    { resourceType: "workspace" }, { resourceId: "<script>" }]) {
    assert.equal(readPlatformContext({ ...page, ...changed }), undefined);
  }
  values.set("sapio.context.1.test", "{");
  assert.equal(readConversationReference(1, "test"), undefined);
  assert.equal(values.size, 0);
  rememberConversationContext(1, "test", page, now + contextLifetime + 10);
  assert.equal(readConversationReference(1, "test"), undefined);
  rememberConversationContext(1, "test", page);
  now += contextLifetime / 2;
  const reference = readConversationReference(1, "test");
  assert.deepEqual(reference.context, page);
  rememberConversationContext(1, "test", reference.context, reference.expires);
  now += contextLifetime / 2;
  assert.equal(readConversationReference(1, "test"), undefined);
});

test("business, thesis and workspace cards require typed identifiers", () => {
  const business = { type: "suggested_action", resourceId: "business:AAPL" };
  const thesis = { type: "suggested_action", resourceId: "write-thesis:MSFT" };
  const settings = { type: "feature_card", resourceId: "settings" };
  const chat = { type: "feature_card", resourceId: "conversation:00112233-4455-6677-8899-aabbccddeeff" };
  assert.deepEqual(platformComponents([chat, { ...chat, resourceId: "conversation:../other" }]), [chat]);
  const catalog = { type: "learning_card", resourceId: "learn-catalog" };
  assert.deepEqual(platformComponents([catalog, { ...catalog, resourceId: "learn-catalog:fake" }]), [catalog]);
  const health = { type: "feature_card", resourceId: "thesis-health" };
  assert.deepEqual(platformComponents([health, { ...health, resourceId: "thesis-health#fake" }]), [health]);
  assert.deepEqual(platformComponents([
    { ...business, resourceId: "business:AAPL/../../" }, { ...thesis, type: "company_card" }, business, thesis, settings,
  ]), [business, thesis, settings]);
});
