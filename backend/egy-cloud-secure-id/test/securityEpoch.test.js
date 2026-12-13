import test from "node:test";
import assert from "node:assert/strict";
import { createMemorySecureIdBackendStore, createFirestoreRestStore } from "../src/firestoreStore.js";

const binding = { boundAction: null, boundTargetId: null, boundContractVersion: null,
  boundSnapshotHash: null, boundSessionId: null, boundChallengeHash: null };

test("factor reset invalidates pre-reset credentials and grants while preserving unused recovery codes", async () => {
  const store = createMemorySecureIdBackendStore({ usersSeed: { alice: { userId: "alice" } } });
  await store.saveCredential({ credentialId: "old-passkey", uid: "alice", active: true }, { expectedSecurityEpoch: 0 });
  await store.createStrongAuthGrant({ grantId: "old-grant", uid: "alice", authMethod: "WEBAUTHN_PASSKEY", nowMs: 1000 });
  await store.saveRecoveryState("alice", { uid: "alice", codes: [
    { tag: "first", usedAtMs: null }, { tag: "second", usedAtMs: null }, { tag: "third", usedAtMs: null }
  ] });
  const result = await store.executeRecoveryFactorResetTransaction("alice", {
    verifyPrimaryFn: async (item) => item.tag === "first",
    verifySecondaryFn: async (item) => item.tag === "second",
    nowMs: 2000
  });
  assert.equal(result.ok, true);
  assert.equal(await store.getSecurityEpoch("alice"), 1);
  assert.equal((await store.getCredential("old-passkey")).active, false);
  assert.equal((await store.listUserCredentials("alice", false)).length, 0);
  await assert.rejects(() => store.peekStrongAuthGrant({ grantId: "old-grant", uid: "alice",
    action: "TEST", nowMs: 2000 }), /SECURITY_EPOCH_STALE/);
  await assert.rejects(() => store.saveCredential({ credentialId: "stale-challenge", uid: "alice", active: true },
    { expectedSecurityEpoch: 0 }), /SECURITY_EPOCH_STALE/);
  await assert.rejects(() => store.createStrongAuthGrant({ grantId: "late-old-passkey", uid: "alice",
    authMethod: "WEBAUTHN_PASSKEY", credentialId: "old-passkey", expectedSecurityEpoch: 0, nowMs: 2000 }),
    /SECURITY_EPOCH_STALE/);
  const recovery = await store.consumeMatchingRecoveryCode("alice", async (item) => item.tag === "third", 2001,
    { grantId: "fresh-recovery", binding });
  assert.equal(recovery.ok, true);
  assert.equal(recovery.grant.securityEpoch, 1);
  await store.saveCredential({ credentialId: "new-passkey", uid: "alice", active: true }, { expectedSecurityEpoch: 1 });
  assert.equal((await store.getCredential("new-passkey")).active, true);
});

test("registration interleaved before reset is invalidated even if recovery verification has started", async () => {
  const store = createMemorySecureIdBackendStore({ usersSeed: { alice: { userId: "alice" } } });
  await store.saveRecoveryState("alice", { uid: "alice", codes: [
    { tag: "first", usedAtMs: null }, { tag: "second", usedAtMs: null }
  ] });
  let release;
  let entered;
  const resumed = new Promise((resolve) => { release = resolve; });
  const paused = new Promise((resolve) => { entered = resolve; });
  const reset = store.executeRecoveryFactorResetTransaction("alice", {
    verifyPrimaryFn: async (item) => { entered(); await resumed; return item.tag === "first"; },
    verifySecondaryFn: async (item) => item.tag === "second", nowMs: 2000
  });
  await paused;
  await store.saveCredential({ credentialId: "racing-passkey", uid: "alice", active: true }, { expectedSecurityEpoch: 0 });
  release();
  assert.equal((await reset).ok, true);
  assert.equal((await store.getCredential("racing-passkey")).active, false);
  await assert.rejects(() => store.updateCredentialUsage("racing-passkey", "alice", 1, 2001),
    /UNKNOWN_OR_REVOKED_CREDENTIAL|SECURITY_EPOCH_STALE/);
});

test("two initial factor registrations cannot both use the same factor-state version", async () => {
  const store = createMemorySecureIdBackendStore({ usersSeed: { alice: { userId: "alice" } } });
  const initial = await store.getSecurityState("alice");
  assert.equal(initial.factorVersion, 0);
  await store.saveCredential({ credentialId: "first", uid: "alice", active: true },
    { expectedSecurityEpoch: initial.securityEpoch, expectedFactorVersion: initial.factorVersion });
  await assert.rejects(() => store.saveCredential({ credentialId: "second", uid: "alice", active: true },
    { expectedSecurityEpoch: initial.securityEpoch, expectedFactorVersion: initial.factorVersion }),
    /STRONG_AUTH_FACTOR_STATE_STALE/);
  assert.equal((await store.listUserCredentials("alice", false)).length, 1);
});

test("Firestore rejects a stale registration challenge in the same transaction that checks the user epoch", async () => {
  let commits = 0;
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) {
      const { documents, transaction } = JSON.parse(init.body);
      assert.equal(transaction, "tx-1");
      return Response.json(documents.map((name) => name.endsWith("/users/alice")
        ? { found: { name, fields: { securityEpoch: { integerValue: "1" } } } }
        : { missing: name }));
    }
    if (url.endsWith(":rollback")) return Response.json({});
    if (url.endsWith(":commit")) { commits++; return Response.json({}); }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({ projectId: "test", databaseId: "(default)",
    useEmulatorNoAuth: true, apiOrigin: "http://localhost:8085", fetchImpl });
  await assert.rejects(() => store.saveCredential({ credentialId: "race", uid: "alice", active: true },
    { expectedSecurityEpoch: 0 }), /SECURITY_EPOCH_STALE/);
  assert.equal(commits, 0);
});
