import { test } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import worker from "../src/index.js";
import { validateStagingPreviewConfig } from "../scripts/verify-staging-guard.mjs";

test("checked-in root and staging explicitly disable preview URLs", () => {
  assert.doesNotThrow(() => validateStagingPreviewConfig());
});

test("staging guard rejects absent, enabled, and duplicate preview URL configuration", () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "staging-preview-"));
  const file = path.join(dir, "wrangler.toml");
  try {
    for (const text of [
      "preview_urls = false\n[env.staging]\n",
      "preview_urls = false\n[env.staging]\npreview_urls = true\n",
      "[env.staging]\npreview_urls = false\n",
      "preview_urls = false\n[env.staging]\npreview_urls = false\npreview_urls = true\n",
      'preview_urls = false\n[env.staging]\npreview_urls = "false"\n',
      "preview_urls = false\n[env.production]\npreview_urls = false\n"
    ]) {
      fs.writeFileSync(file, text);
      assert.throws(() => validateStagingPreviewConfig(file), /STAGING_GUARD_FAILED/);
    }
    fs.writeFileSync(file, "preview_urls = false\n[env.staging]\npreview_urls = false # explicit\n[env.production]\npreview_urls = true\n");
    assert.doesNotThrow(() => validateStagingPreviewConfig(file));
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test("staging Worker refuses production bindings before opening a persistent store", async () => {
  const staging = {
    ENVIRONMENT: "staging",
    ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp.staging",
    FIREBASE_PROJECT_ID: "staging-test",
    FIREBASE_DATABASE_ID: "(default)"
  };
  for (const wrong of [
    { FIREBASE_PROJECT_ID: "gen-lang-client-0790708955" },
    { FIREBASE_DATABASE_ID: "ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b" },
    { ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp" },
    { ANDROID_PACKAGE_NAME: "" }
  ]) {
    const response = await worker.fetch(new Request("https://example.invalid/health"), { ...staging, ...wrong });
    assert.equal(response.status, 503);
    assert.equal(response.headers.get("Cache-Control"), "no-store");
    assert.deepEqual(await response.json(), { error: "STAGING_ISOLATION_MISCONFIGURED" });
  }
  const isolated = await worker.fetch(new Request("https://example.invalid/health"), staging);
  assert.equal(isolated.status, 503);
  assert.equal((await isolated.json()).error, "PERSISTENT_STORE_NOT_CONFIGURED");
});

test("staging privacy route cannot bypass the staging binding guard", async () => {
  const env = {
    ENVIRONMENT: "staging", FIREBASE_PROJECT_ID: "etafaqna-staging",
    FIREBASE_DATABASE_ID: "(default)", ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp"
  };
  const response = await worker.fetch(new Request("https://example.invalid/privacy"), env);
  assert.equal(response.status, 503);
  assert.deepEqual(await response.json(), { error: "STAGING_ISOLATION_MISCONFIGURED" });
});
