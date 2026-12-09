import assert from "node:assert/strict";
import test from "node:test";

const user = { id: 21, firstName: "Local", lastName: null, email: "local@example.test", role: "USER" };
const input = JSON.stringify({ clientMessageId: "16d95365-e89f-4e15-95f5-a92ec938393f", content: "Question" });
const streamPath = "/api/conversations/messages/stream";

for (const cookieMode of [false, true]) {
  test(`refreshes ${cookieMode ? "cookie" : "bearer"} auth and reuses the original request body`, async (t) => {
    const previousMode = process.env.NEXT_PUBLIC_AUTH_COOKIES;
    process.env.NEXT_PUBLIC_AUTH_COOKIES = String(cookieMode);
    t.after(() => {
      if (previousMode === undefined) delete process.env.NEXT_PUBLIC_AUTH_COOKIES;
      else process.env.NEXT_PUBLIC_AUTH_COOKIES = previousMode;
    });
    const auth = await import(`../src/lib/auth.ts?cookie=${cookieMode}`);
    const storage = new Map();
    const calls = [];
    globalThis.window = {
      localStorage: {
        getItem: (key) => storage.get(key) ?? null,
        setItem: (key, value) => storage.set(key, value),
        removeItem: (key) => storage.delete(key),
      },
      location: { pathname: "/sapio-ai", replace: () => assert.fail("Session should be refreshed") },
    };
    t.after(() => { delete globalThis.window; });
    auth.writeSession({ user, accessToken: cookieMode ? "" : "old-token", refreshToken: cookieMode ? "" : "old-refresh" });
    t.mock.method(globalThis, "fetch", async (path, init) => {
      calls.push({ path, init });
      if (calls.length === 1) return new Response("{}", { status: 401 });
      if (path === "/api/auth/refresh") {
        return Response.json(cookieMode ? { user } : { user, accessToken: "new-token", refreshToken: "new-refresh" });
      }
      return new Response("event: delta\ndata: {}\n\n", { headers: { "content-type": "text/event-stream" } });
    });
    const result = await auth.apiResponse(streamPath, { method: "POST", body: input, headers: { Accept: "text/event-stream" } });
    assert.equal(result.headers.get("content-type"), "text/event-stream");
    assert.deepEqual(calls.map((call) => call.path), [streamPath, "/api/auth/refresh", streamPath]);
    assert.equal(calls[0].init.body, calls[2].init.body);
    assert.equal(calls[2].init.headers.Accept, "text/event-stream");
    assert.equal(calls[2].init.headers.Authorization, cookieMode ? undefined : "Bearer new-token");
    assert.equal(calls[2].init.credentials, cookieMode ? "include" : "same-origin");
  });
}
