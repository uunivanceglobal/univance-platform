import fs from "node:fs";
import { test } from "node:test";
import assert from "node:assert/strict";

const html = fs.readFileSync(new URL("../admin-panel/index.html", import.meta.url), "utf8");
const app = fs.readFileSync(new URL("../admin-panel/app.js", import.meta.url), "utf8");
const backend = fs.readFileSync(new URL("../backend/functions/src/index.ts", import.meta.url), "utf8");
const storageRules = fs.readFileSync(new URL("../firebase/storage.rules", import.meta.url), "utf8");

test("every static Admin Console element reference exists in the page", () => {
  const ids = new Set(html.split('id="').slice(1).map(part => part.split('"')[0]));
  const references = app.split("$('").slice(1).map(part => part.split("')")[0]);
  const missing = [...new Set(references)].filter(id => id && !id.includes("+") && !ids.has(id));
  assert.deepEqual(missing, []);
});

test("each navigation destination has a matching page section", () => {
  const pages = [...html.matchAll(/data-page="([^"]+)"/g)].map(match => match[1]);
  for (const page of pages) assert.ok(html.includes('id="page-' + page + '"'), page);
});

test("admin broadcast action is wired to a server callable", () => {
  assert.ok(html.includes('id="sendBroadcast"'));
  assert.ok(app.includes("sendBroadcastNotification"));
  assert.ok(backend.includes("export const sendBroadcastNotification = onCall"));
});

test("content image upload control and permission-protected storage path are present", () => {
  assert.ok(html.includes('id="contentImageFile"'));
  assert.ok(app.includes("managed-content/"));
  assert.ok(storageRules.includes("function contentAdmin()"));
});
