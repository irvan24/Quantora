import assert from "node:assert/strict";
import test from "node:test";

test("public demo keeps the root and Sapio AI reachable", async () => {
  process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO = "true";
  const demo = await import(`../src/lib/demo.ts?demo=on`);
  assert.equal(demo.isPublicDemo(), true);
  assert.equal(demo.signedInHome(), "/");
  for (const path of ["/", "/sapio-ai", "/sapio-ai/16d95365-e89f-4e15-95f5-a92ec938391f"]) {
    assert.equal(demo.isDemoPublicPath(path), true, path);
    assert.equal(demo.demoRedirectPath(path), null, path);
  }
});

test("public demo redirects auth and platform pages to the chatbot", async () => {
  process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO = "true";
  const demo = await import(`../src/lib/demo.ts?demo=redirect`);
  for (const path of ["/login", "/signup", "/forgot-password", "/reset-password", "/settings", "/onboarding", "/home", "/learn", "/research", "/portfolio", "/watchlist", "/plan", "/theses", "/journal", "/company/AAPL"]) {
    assert.equal(demo.isDemoPublicPath(path), false, path);
    assert.equal(demo.demoRedirectPath(path), "/", path);
  }
});

test("platform mode does not rewrite routes", async () => {
  process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO = "false";
  const demo = await import(`../src/lib/demo.ts?demo=off`);
  assert.equal(demo.isPublicDemo(), false);
  assert.equal(demo.signedInHome(), "/home");
  assert.equal(demo.demoRedirectPath("/research"), null);
});
