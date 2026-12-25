import assert from "node:assert/strict";
import test from "node:test";

function installStorage(store = new Map()) {
  globalThis.window = globalThis;
  globalThis.localStorage = {
    getItem(key) {
      return store.has(key) ? store.get(key) : null;
    },
    setItem(key, value) {
      store.set(key, String(value));
    },
  };
  return store;
}

test("demo welcome stays visible until the visitor dismisses it", async () => {
  const store = installStorage();
  const welcome = await import(`../src/lib/demo-welcome.ts?welcome=fresh`);
  assert.equal(welcome.hasDismissedDemoWelcome(), false);
  welcome.dismissDemoWelcome();
  assert.equal(store.get(welcome.DEMO_WELCOME_KEY), "true");
  assert.equal(welcome.hasDismissedDemoWelcome(), true);
});

test("demo welcome still opens when browser storage is unavailable", async () => {
  globalThis.window = globalThis;
  globalThis.localStorage = {
    getItem() {
      throw new Error("blocked");
    },
    setItem() {
      throw new Error("blocked");
    },
  };
  const welcome = await import(`../src/lib/demo-welcome.ts?welcome=blocked`);
  assert.equal(welcome.hasDismissedDemoWelcome(), false);
  welcome.dismissDemoWelcome();
  assert.equal(welcome.hasDismissedDemoWelcome(), false);
});
