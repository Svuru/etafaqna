import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";
import { stagingPrivacyPage } from "../src/privacy.js";

const env = { ENVIRONMENT: "staging", FIREBASE_PROJECT_ID: "etafaqna-staging", FIREBASE_DATABASE_ID: "(default)", ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp.staging" };
for (const path of ["/privacy", "/delete-account"]) {
  test(path + " is readable without signing in and offers a manual deletion request", async () => {
    const req = new Request("https://staging.example" + path);
    const res = await worker.fetch(req, env);
    assert.equal(res.status, 200);
    assert.match(res.headers.get("content-type"), /text\/html/);
    const html = await res.text();
    assert.match(html, /mailto:miro@outlook.ie\?subject=/);
    assert.match(html, /كل عقد مشترك/);
    assert.ok(html.includes(path === "/privacy" ? 'href="/delete-account"' : 'href="/privacy"'));
    assert.equal(await (await worker.fetch(new Request(req, { method: "HEAD" }), env)).text(), "");
    assert.equal(stagingPrivacyPage(req, { ...env, ENVIRONMENT: "production" }), null);
    assert.equal(stagingPrivacyPage(req, { ...env, FIREBASE_PROJECT_ID: "other" }), null);
  });
}
