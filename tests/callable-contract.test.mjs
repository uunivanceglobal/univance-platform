import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const androidPath = new URL("../app/src/main/java/com/univance/global/MainActivity.kt", import.meta.url);
const adminPath = new URL("../admin-panel/app.js", import.meta.url);
const backendPath = new URL("../backend/functions/src/index.ts", import.meta.url);

test("Android and Admin Console callable names are exported by the Firebase backend", async () => {
  const [android, admin, backend] = await Promise.all([
    readFile(androidPath, "utf8"),
    readFile(adminPath, "utf8"),
    readFile(backendPath, "utf8"),
  ]);

  const androidCalls = [...android.matchAll(/getHttpsCallable\(["']([^"']+)["']\)/g)].map((match) => match[1]);
  const adminCalls = [...admin.matchAll(/callable\(["']([^"']+)["']/g)].map((match) => match[1]);
  const exported = new Set([...backend.matchAll(/export const ([A-Za-z0-9_]+)\s*=/g)].map((match) => match[1]));

  assert.ok(androidCalls.length > 0, "Android should declare Firebase callable integrations");
  assert.ok(adminCalls.length > 0, "Admin Console should declare Firebase callable integrations");
  assert.match(backend, /token\\.length < 40 \\|\\| \/\\\\s\/\.test\\(token\\)/, "FCM token validation should reject whitespace characters");
  for (const name of [...new Set([...androidCalls, ...adminCalls])]) {
    assert.ok(exported.has(name), `Firebase callable "${name}" is referenced by a client but is not exported by the backend`);
  }
});
