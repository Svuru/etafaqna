import test from "node:test";
import assert from "node:assert/strict";
import { createSecureIdHandler } from "../src/handler.js";
import { createFirestoreRestStore, createMemorySecureIdBackendStore } from "../src/firestoreStore.js";
import { aesGcmEncryptString, computeTotpCodeForStep, deriveRecoveryPepperKey,
  hashRecoveryCodeHmac, importAesGcmKeyFromBase64 } from "../src/crypto.js";

const binding = { boundAction: null, boundTargetId: null, boundContractVersion: null,
  boundSnapshotHash: null, boundSessionId: null, boundChallengeHash: null };

test("concurrent in-memory recovery consumption creates at most one grant", async () => {
  const store = createMemorySecureIdBackendStore();
  await store.saveRecoveryState("alice", { uid: "alice", codes: [{ hashHex: "x", usedAtMs: null }] });
  const outcomes = await Promise.all(Array.from({ length: 10 }, (_, i) =>
    store.consumeMatchingRecoveryCode("alice", async () => { await Promise.resolve(); return true; },
      1000, { grantId: `grant-${i}`, binding })
  ));
  assert.equal(outcomes.filter((r) => r.ok).length, 1);
  const winner = outcomes.find((r) => r.ok);
  const grant = await store.peekStrongAuthGrant({
    grantId: winner.grant.grantId, uid: "alice", action: "RECOVERY", nowMs: 1000
  });
  assert.equal(grant.authMethod, "RECOVERY_CODE");
  assert.equal((await store.getRecoveryState("alice")).codes[0].usedAtMs, 1000);
});

test("successful recovery returns grant even if rate-limit cleanup conflicts", async () => {
  const store = createMemorySecureIdBackendStore();
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => 1000 });
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const call = (path, body = undefined) => handler(new Request(`https://staging.example${path}`, {
    method: "POST", headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    ...(body ? { body: JSON.stringify(body) } : {})
  }), env);
  const generated = await call("/v1/recovery/generate");
  assert.equal(generated.status, 200);
  const { codes } = await generated.json();
  store.resetRateLimit = async () => { throw new Error("FIRESTORE_TX_COMMIT_FAILED:409"); };
  const res = await call("/v1/recovery/consume", { code: codes[0] });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.ok(body.strongAuthGrantId);
  assert.equal((await store.getRecoveryState("alice")).codes[0].usedAtMs, 1000);
  assert.equal((await store.peekStrongAuthGrant({ grantId: body.strongAuthGrantId,
    uid: "alice", action: "RECOVERY", nowMs: 1000 })).authMethod, "RECOVERY_CODE");
});

test("successful factor reset is reported even if post-commit rate cleanup conflicts", async () => {
  const store = createMemorySecureIdBackendStore();
  const nowMs = 1000;
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => nowMs });
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const call = (path, body = undefined) => handler(new Request(`https://staging.example${path}`, {
    method: "POST", headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    ...(body ? { body: JSON.stringify(body) } : {})
  }), env);
  const { codes } = await (await call("/v1/recovery/generate")).json();
  store.resetRateLimit = async () => { throw new Error("FIRESTORE_TX_COMMIT_FAILED:409"); };
  const res = await call("/v1/recovery/reset-factors", { primaryCode: codes[0], secondaryCode: codes[1] });
  assert.equal(res.status, 200);
  assert.equal((await res.json()).recoveryHoldUntilMs, nowMs + 24 * 60 * 60 * 1000);
  const state = await store.getRecoveryState("alice");
  assert.equal(state.codes.filter((item) => item.usedAtMs === nowMs).length, 2);
});

test("Firestore recovery code, masked metadata and grant are one transaction", async () => {
  const root = "projects/test/databases/(default)/documents";
  const commits = [];
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) {
      const { documents } = JSON.parse(init.body);
      return Response.json(documents.map((name) => ({ found: { name, fields: {
        uid: { stringValue: "alice" }, generatedAtMs: { integerValue: "10" },
        codes: { arrayValue: { values: [{ mapValue: { fields: {
          hashHex: { stringValue: "abc" }, usedAtMs: { nullValue: null }
        } } }] } }
      } } })));
    }
    if (url.endsWith(":commit")) { commits.push(JSON.parse(init.body)); return Response.json({}); }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  const result = await store.consumeMatchingRecoveryCode("alice", async () => true, 1000,
    { grantId: "grant1", binding });
  assert.equal(result.ok, true);
  assert.equal(result.grant.grantId, "grant1");
  assert.equal(commits.length, 1);
  assert.equal(commits[0].transaction, "tx-1");
  assert.deepEqual(commits[0].writes.map((w) => w.update.name), [
    `${root}/secureIdServerRecovery/alice`, `${root}/users/alice/recoveryState/config`,
    `${root}/secureIdStrongAuthGrants/grant1`
  ]);
  assert.deepEqual(commits[0].writes[2].currentDocument, { exists: false });
});

test("a lost recovery commit response stays uncertain and does not retry", async () => {
  let commits = 0;
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) return Response.json([{ found: {
      name: JSON.parse(init.body).documents[0], fields: { codes: { arrayValue: { values: [
        { mapValue: { fields: { hashHex: { stringValue: "x" }, usedAtMs: { nullValue: null } } } }
      ] } } }
    } }]);
    if (url.endsWith(":commit")) { commits++; throw new TypeError("simulated network drop"); }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  await assert.rejects(() => store.consumeMatchingRecoveryCode("alice", async () => true, 1000,
    { grantId: "grant1", binding }), /FIRESTORE_TX_COMMIT_UNCERTAIN/);
  assert.equal(commits, 1);
});

test("TOTP verification atomically creates a grant and cleanup errors do not hide success", async () => {
  const store = createMemorySecureIdBackendStore();
  let nowMs = 60_000;
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => nowMs });
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const call = (path, body = undefined) => handler(new Request(`https://staging.example${path}`, {
    method: "POST", headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    ...(body ? { body: JSON.stringify(body) } : {})
  }), env);
  const setup = await call("/v1/totp/setup");
  const { manualSecret } = await setup.json();
  const firstCode = await computeTotpCodeForStep(manualSecret, 2);
  store.resetRateLimit = async () => { throw new Error("FIRESTORE_TX_COMMIT_FAILED:409"); };
  assert.equal((await call("/v1/totp/confirm", { code: firstCode })).status, 200);
  nowMs += 30_000;
  const nextCode = await computeTotpCodeForStep(manualSecret, 3);
  const response = await call("/v1/totp/verify", { code: nextCode });
  assert.equal(response.status, 200);
  const grantId = (await response.json()).strongAuthGrantId;
  assert.equal((await store.getTotpState("alice")).lastUsedStep, 3);
  assert.equal((await store.peekStrongAuthGrant({ grantId, uid: "alice", action: "TEST", nowMs })).authMethod,
    "SERVER_TOTP");
  assert.equal((await call("/v1/totp/verify", { code: nextCode })).status, 403);
});

test("TOTP replay race issues only one grant in the memory store", async () => {
  const store = createMemorySecureIdBackendStore();
  await store.saveTotpState("alice", { enabled: true, activeEncrypted: {}, lastUsedStep: 1 });
  const results = await Promise.all(Array.from({ length: 10 }, (_, i) =>
    store.verifyTotpTransaction("alice", async () => { await Promise.resolve(); return { ok: true, matchedStep: 2 }; },
      1000, { grantId: `totp-${i}`, binding })
  ));
  assert.equal(results.filter((r) => r.ok).length, 1);
  assert.equal((await store.getTotpState("alice")).lastUsedStep, 2);
});

test("Firestore TOTP verification writes step and grant atomically, and never retries a lost commit response", async () => {
  let mode = "success";
  const commits = [];
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) return Response.json([{ found: {
      name: JSON.parse(init.body).documents[0], fields: { uid: { stringValue: "alice" },
        lastUsedStep: { integerValue: "1" }, enabled: { booleanValue: true } }
    } }]);
    if (url.endsWith(":commit")) {
      commits.push(JSON.parse(init.body));
      if (mode === "lost") throw new TypeError("network response lost");
      return Response.json({});
    }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  const verify = async () => ({ ok: true, matchedStep: 2 });
  const result = await store.verifyTotpTransaction("alice", verify, 1000, { grantId: "totp1", binding });
  assert.equal(result.grant.authMethod, "SERVER_TOTP");
  assert.equal(commits.length, 1);
  assert.equal(commits[0].writes.length, 2);
  assert.match(commits[0].writes[0].update.name, /secureIdServerTotp\/alice$/);
  assert.match(commits[0].writes[1].update.name, /secureIdStrongAuthGrants\/totp1$/);
  assert.deepEqual(commits[0].writes[1].currentDocument, { exists: false });
  mode = "lost";
  await assert.rejects(() => store.verifyTotpTransaction("alice", verify, 1000,
    { grantId: "totp2", binding }), /FIRESTORE_TX_COMMIT_UNCERTAIN/);
  assert.equal(commits.length, 2);
});

test("credential endpoints reject a body-supplied target for a different action", async () => {
  const store = createMemorySecureIdBackendStore();
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }) });
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const paths = [
    ["POST", "/v1/webauthn/register/options", "totp_disable"],
    ["POST", "/v1/webauthn/register/verify", "totp_disable"],
    ["POST", "/v1/totp/setup", "passkey_enroll"],
    ["POST", "/v1/totp/confirm", "passkey_enroll"],
    ["POST", "/v1/totp/disable", "passkey_enroll"],
    ["POST", "/v1/recovery/generate", "passkey_enroll"],
    ["DELETE", "/v1/webauthn/credentials/credential-1", "credential-2"]
  ];
  for (const [method, path, targetId] of paths) {
    const res = await handler(new Request(`https://staging.example${path}`, { method,
      headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
      body: JSON.stringify({ targetId }) }), env);
    assert.equal(res.status, 403, `${path} must reject another action's target`);
    assert.equal((await res.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");
  }
});

test("passkey grant consumption and TOTP disable happen together", async () => {
  const store = createMemorySecureIdBackendStore();
  await store.saveTotpState("alice", { enabled: true, activeEncrypted: {} });
  await store.createStrongAuthGrant({ grantId: "disable-grant", uid: "alice", authMethod: "WEBAUTHN_PASSKEY",
    boundAction: "CREDENTIAL_MANAGE", boundTargetId: "totp_disable", nowMs: 1000 });
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => 1000 });
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const res = await handler(new Request("https://staging.example/v1/totp/disable", {
    method: "POST", headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    body: JSON.stringify({ strongAuthGrantId: "disable-grant", targetId: "totp_disable" })
  }), env);
  assert.equal(res.status, 200);
  assert.equal(await store.getTotpState("alice"), null);
  await assert.rejects(() => store.peekStrongAuthGrant({ grantId: "disable-grant", uid: "alice",
    action: "CREDENTIAL_MANAGE", targetId: "totp_disable", nowMs: 1000 }), /ALREADY_USED/);
});

test("Firestore passkey-grant consumption and factor disable share one commit", async () => {
  const commits = [];
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) {
      const { documents } = JSON.parse(init.body);
      return Response.json(documents.map((name) => ({ found: { name, fields: name.includes("secureIdServerTotp")
        ? { enabled: { booleanValue: true }, activeEncrypted: { mapValue: { fields: {} } } }
        : { uid: { stringValue: "alice" }, authMethod: { stringValue: "WEBAUTHN_PASSKEY" },
            boundAction: { stringValue: "CREDENTIAL_MANAGE" }, boundTargetId: { stringValue: "totp_disable" },
            expiresAtMs: { integerValue: "300000" }, usedAtMs: { nullValue: null } }
      } })));
    }
    if (url.endsWith(":commit")) { commits.push(JSON.parse(init.body)); return Response.json({}); }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  const params = { grantId: "passkey-grant", uid: "alice", action: "CREDENTIAL_MANAGE",
    targetId: "totp_disable", allowedMethods: ["WEBAUTHN_PASSKEY"], nowMs: 1000 };
  assert.equal((await store.disableTotpTransaction("alice", async () => ({ ok: true }), params)).ok, true);
  assert.equal(commits.length, 1);
  assert.equal(commits[0].writes.length, 4);
  assert.match(commits[0].writes[0].update.name, /secureIdStrongAuthGrants\/passkey-grant$/);
  assert.match(commits[0].writes[1].delete, /secureIdServerTotp\/alice$/);
  assert.match(commits[0].writes[2].update.name, /users\/alice\/recoveryState\/config$/);
  assert.equal(commits[0].writes[3].update.fields.securityFactorVersion.integerValue, "1");
});

test("TOTP counter rechecks the limit after a competing update and never retries an uncertain write", async () => {
  const version = "2026-01-02T03:04:05.000001Z";
  for (const scenario of ["conflict", "timeout"]) {
    let reads = 0;
    let writes = 0;
    const store = createFirestoreRestStore({
      projectId: "test", databaseId: "(default)", useEmulatorNoAuth: true,
      apiOrigin: "http://localhost:8085",
      fetchImpl: async (url, init) => {
        const body = JSON.parse(init.body);
        if (url.endsWith(":batchGet")) {
          reads++;
          return Response.json([{ found: { name: body.documents[0], updateTime: version,
            fields: { count: { integerValue: reads === 1 ? "4" : "5" }, resetAtMs: { integerValue: "10000" } }
          } }]);
        }
        assert.ok(url.endsWith(":commit"));
        writes++;
        assert.deepEqual(body.writes[0].currentDocument, { updateTime: version });
        assert.equal(body.writes[0].update.fields.count.integerValue, "5");
        if (scenario === "timeout") return new Response(null, { status: 504 });
        return Response.json({ error: { status: "FAILED_PRECONDITION" } }, { status: 400 });
      }
    });
    const result = store.checkAndIncrementRateLimit("totp:alice", 5, 9000, 1000);
    if (scenario === "timeout") await assert.rejects(result, /COMMIT_UNCERTAIN/);
    else assert.deepEqual(await result, { allowed: false, remaining: 0, resetAtMs: 10000 });
    assert.equal(writes, 1);
    assert.equal(reads, scenario === "timeout" ? 1 : 2);
  }
});

test("TOTP worst-case conflicts and cleanup stay within the Workers Free subrequest budget", async () => {
  let fetchCount = 0;
  let txNumber = 0;
  const attempts = { limit: 0, totp: 0, cleanup: 0 };
  const key64 = Buffer.alloc(32, 7).toString("base64");
  const aesKey = await importAesGcmKeyFromBase64(key64);
  const secret = "JBSWY3DPEHPK3PXP";
  const encrypted = await aesGcmEncryptString(aesKey, secret, "totp:alice");
  const firestoreValue = (v) => {
    if (v === null) return { nullValue: null };
    if (typeof v === "boolean") return { booleanValue: v };
    if (typeof v === "number") return { integerValue: String(v) };
    if (typeof v === "string") return { stringValue: v };
    return { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, firestoreValue(x)])) } };
  };
  const fetchImpl = async (url, init) => {
    fetchCount++;
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: `tx-${++txNumber}` });
    if (url.endsWith(":batchGet")) {
      const { documents } = JSON.parse(init.body);
      return Response.json(documents.map((name) => {
        if (name.includes("secureIdRateLimits")) {
          if (attempts.limit < 3) return { missing: name };
          return { found: { name, fields: { count: { integerValue: "1" }, resetAtMs: { integerValue: "100000" } } } };
        }
        const state = { uid: "alice", enabled: true, activeEncrypted: encrypted, lastUsedStep: 1 };
        return { found: { name, fields: Object.fromEntries(Object.entries(state).map(([k, v]) => [k, firestoreValue(v)])) } };
      }));
    }
    if (url.endsWith(":commit")) {
      const { writes } = JSON.parse(init.body);
      const first = writes[0];
      const kind = first.delete ? "cleanup" : first.update.name.includes("secureIdRateLimits") ? "limit" : "totp";
      if (kind === "limit") assert.deepEqual(first.currentDocument, { exists: false });
      attempts[kind]++;
      const failUntil = { limit: 2, totp: 5, cleanup: 3 }[kind];
      return attempts[kind] <= failUntil ? Response.json({ error: "ABORTED" }, { status: 409 }) : Response.json({});
    }
    if (url.endsWith(":rollback")) return Response.json({});
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => 60_000 });
  const req = new Request("https://staging.example/v1/totp/verify", { method: "POST",
    headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    body: JSON.stringify({ code: await computeTotpCodeForStep(secret, 2) }) });
  const res = await handler(req, { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: key64 });
  assert.equal(res.status, 200);
  assert.deepEqual(attempts, { limit: 3, totp: 6, cleanup: 3 });
  assert.equal(fetchCount, 33);
  // Two cold JWKS requests and one OAuth request are not made by this mock.
  assert.ok(fetchCount + 3 < 50);
});

test("recovery worst-case conflicts and cleanup stay within the Workers Free subrequest budget", async () => {
  let fetchCount = 0;
  let txNumber = 0;
  const attempts = { limit: 0, recovery: 0, cleanup: 0 };
  const env = { FIREBASE_PROJECT_ID: "test", TOTP_ENCRYPTION_KEY: Buffer.alloc(32, 7).toString("base64") };
  const code = "ABCD-EFGH-JKLM";
  const key = await deriveRecoveryPepperKey(env);
  const entry = { ...(await hashRecoveryCodeHmac(code, key)), usedAtMs: null };
  const firestoreValue = (v) => {
    if (v === null) return { nullValue: null };
    if (typeof v === "boolean") return { booleanValue: v };
    if (typeof v === "number") return { integerValue: String(v) };
    if (typeof v === "string") return { stringValue: v };
    if (Array.isArray(v)) return { arrayValue: { values: v.map(firestoreValue) } };
    return { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, firestoreValue(x)])) } };
  };
  const fetchImpl = async (url, init) => {
    fetchCount++;
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: `tx-${++txNumber}` });
    if (url.endsWith(":batchGet")) {
      const { documents } = JSON.parse(init.body);
      return Response.json(documents.map((name) => {
        if (name.includes("secureIdRateLimits")) {
          if (attempts.limit < 3) return { missing: name };
          return { found: { name, fields: { count: { integerValue: "1" }, resetAtMs: { integerValue: "100000" } } } };
        }
        const state = { uid: "alice", generatedAtMs: 1000, codes: [entry] };
        return { found: { name, fields: Object.fromEntries(Object.entries(state).map(([k, v]) => [k, firestoreValue(v)])) } };
      }));
    }
    if (url.endsWith(":commit")) {
      const { writes } = JSON.parse(init.body);
      const first = writes[0];
      const kind = first.delete ? "cleanup" : first.update.name.includes("secureIdRateLimits") ? "limit" : "recovery";
      attempts[kind]++;
      const failUntil = { limit: 2, recovery: 5, cleanup: 3 }[kind];
      return attempts[kind] <= failUntil ? Response.json({ error: "ABORTED" }, { status: 409 }) : Response.json({});
    }
    if (url.endsWith(":rollback")) return Response.json({});
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "alice" }), nowProvider: () => 60_000 });
  const req = new Request("https://staging.example/v1/recovery/consume", { method: "POST",
    headers: { Authorization: "Bearer token", "Content-Type": "application/json" },
    body: JSON.stringify({ code }) });
  const res = await handler(req, env);
  assert.equal(res.status, 200);
  assert.deepEqual(attempts, { limit: 3, recovery: 6, cleanup: 3 });
  assert.equal(fetchCount, 36);
  assert.ok(fetchCount + 3 < 50);
});
