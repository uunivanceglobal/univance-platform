import fs from "node:fs";
import { test } from "node:test";
import assert from "node:assert/strict";

const html = fs.readFileSync(new URL("../admin-panel/index.html", import.meta.url), "utf8");
const app = fs.readFileSync(new URL("../admin-panel/app.js", import.meta.url), "utf8");
const backend = fs.readFileSync(new URL("../backend/functions/src/index.ts", import.meta.url), "utf8");

test("every static Admin Console element reference exists in the page", () => {
  const ids = new Set([...html.matchAll(/\\bid="([^"]+)"/g)].map(match => match[1]));
  const references = [...app.matchAll(/\\$\\('([^']+)'\\)/g)].map(match => match[1]);
  const missing = [...new Set(references)].filter(id => !ids.has(id));
  assert.deepEqual(missing, []);
});

test("each navigation destination has a matching page section", () => {
  const pages = [...html.matchAll(/data-page="([^"]+)"/g)].map(match => match[1]);
  for (const page of pages) assert.match(html, new RegExp('id="page-' + page + '"'));
});

test("admin broadcast action is wired to a server callable", () => {
  assert.match(html, /id="sendBroadcast"/);
  assert.match(app, /sendBroadcastNotification/);
  assert.match(backend, /export const sendBroadcastNotification = onCall/);
});

test("content image upload control and permission-protected storage path are present", () => {
  assert.match(html, /id="contentImageFile"/);
  assert.match(app, /managed-content\//);
  assert.match(fs.readFileSync(new URL("../firebase/storage.rules", import.meta.url), "utf8"), /function contentAdmin\(\)/);
});
