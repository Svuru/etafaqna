import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { AsyncLocalStorage } from "node:async_hooks";
import { createSecureIdHandler } from "../src/handler.js";
import { createFirestoreRestStore } from "../src/firestoreStore.js";
import {
  computeCanonicalSnapshotHashV3,
  computeTotpCodeForStep,
  fromBase64Url,
  generateAuthenticityRefCode,
  sha256Bytes,
  toBase64Url
} from "../src/crypto.js";

const PROJECT_ID = process.env.GCP_PROJECT || "demo-etafaqna-test";
const EMULATOR_ORIGIN = `http://${process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"}`;
const TEST_TOTP_KEY_B64 = Buffer.from("0123456789abcdef0123456789abcdef", "utf8").toString("base64");

function makeEnv(extra = {}) {
  return {
    FIREBASE_PROJECT_ID: PROJECT_ID,
    FIREBASE_DATABASE_ID: "(default)",
    RP_ID: "auth.etafaqna.app",
    RP_NAME: "Egy Cloud Secure ID",
    RP_ORIGIN: "https://auth.etafaqna.app,android:apk-key-hash:abc123",
    ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp",
    ANDROID_APK_SHA256_FINGERPRINT: "AA:BB:CC:DD",
    TOTP_ENCRYPTION_KEY: TEST_TOTP_KEY_B64,
    ...extra
  };
}

const requestCounterAls = new AsyncLocalStorage();

function createInstrumentedFetch() {
  const counters = {
    reads: 0,
    writes: 0,
    queries: 0,
    txBegins: 0,
    txCommits: 0,
    txRollbacks: 0,
    subrequests: 0
  };
  let simulateQuotaError = false;

  const bump = (field, delta = 1) => {
    counters[field] += delta;
    const reqStore = requestCounterAls.getStore();
    if (reqStore) {
      reqStore[field] = (reqStore[field] || 0) + delta;
    }
  };

  const instrumentedFetch = async (url, init = {}) => {
    const u = String(url);
    if (simulateQuotaError && u.includes("/documents")) {
      return new Response(
        JSON.stringify({ error: { code: 429, message: "RESOURCE_EXHAUSTED: Quota exceeded" } }),
        { status: 429, headers: { "Content-Type": "application/json" } }
      );
    }

    bump("subrequests", 1);
    const method = (init.method || "GET").toUpperCase();
    if (u.endsWith(":beginTransaction")) bump("txBegins", 1);
    else if (u.endsWith(":commit")) {
      bump("txCommits", 1);
      try {
        const parsed = JSON.parse(init.body || "{}");
        bump("writes", Array.isArray(parsed.writes) ? parsed.writes.length : 1);
      } catch {
        bump("writes", 1);
      }
    } else if (u.endsWith(":rollback")) bump("txRollbacks", 1);
    else if (u.endsWith(":batchGet")) bump("reads", 1);
    else if (u.endsWith(":runQuery")) bump("queries", 1);
    else if (method === "GET") bump("reads", 1);
    else if (method === "PATCH" || method === "POST" || method === "DELETE") bump("writes", 1);

    return fetch(url, init);
  };

  return {
    counters,
    fetchImpl: instrumentedFetch,
    resetCounters() {
      for (const k of Object.keys(counters)) counters[k] = 0;
    },
    setQuotaError(enabled) {
      simulateQuotaError = enabled;
    }
  };
}

async function clearEmulatorDatabase() {
  const res = await fetch(
    `${EMULATOR_ORIGIN}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" }
  );
  if (!res.ok) {
    throw new Error(`EMULATOR_CLEAR_FAILED:${res.status}`);
  }
}

async function seedEmulatorDoc(relPath, fieldsObj) {
  const res = await fetch(
    `${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents/${relPath}`,
    {
      method: "PATCH",
      headers: {
        Authorization: "Bearer owner",
        "Content-Type": "application/json"
      },
      body: JSON.stringify({ fields: fieldsObj })
    }
  );
  if (!res.ok) {
    throw new Error(`SEED_FAILED:${relPath}:${res.status}:${await res.text()}`);
  }
}

function makeHarness({ fixedNowMs = null } = {}) {
  const instr = createInstrumentedFetch();
  const store = createFirestoreRestStore({
    projectId: PROJECT_ID,
    databaseId: "(default)",
    clientEmail: "emulator@test.invalid",
    privateKeyPem: "unused-in-emulator",
    apiOrigin: EMULATOR_ORIGIN,
    useEmulatorNoAuth: true,
    fetchImpl: instr.fetchImpl
  });

  let currentUid = "alice_em_1";
  let nowVal = fixedNowMs || Date.now();
  const handler = createSecureIdHandler({
    store,
    verifyToken: async (token) => {
      const uid =
        typeof token === "string" && token.startsWith("uid:")
          ? token.slice(4)
          : currentUid;
      return {
        uid,
        email: `${uid}@example.com`,
        name: uid
      };
    },
    nowProvider: () => (fixedNowMs !== null ? nowVal : Date.now())
  });

  return {
    store,
    handler,
    instr,
    setUid(uid) {
      currentUid = uid;
    },
    getNow() {
      return nowVal;
    },
    setNow(ms) {
      nowVal = ms;
    }
  };
}

// Minimal ES256 WebAuthn CBOR helper for emulator concurrency tests
function emCborHead(major, n) {
  if (n < 24) return Uint8Array.from([(major << 5) | n]);
  if (n < 256) return Uint8Array.from([(major << 5) | 24, n]);
  return Uint8Array.from([(major << 5) | 25, (n >> 8) & 0xff, n & 0xff]);
}

function emConcat(...chunks) {
  const total = chunks.reduce((acc, c) => acc + c.length, 0);
  const out = new Uint8Array(total);
  let off = 0;
  for (const c of chunks) {
    out.set(c, off);
    off += c.length;
  }
  return out;
}

function emEncodeCbor(val) {
  if (typeof val === "number") return val >= 0 ? emCborHead(0, val) : emCborHead(1, -1 - val);
  if (val instanceof Uint8Array) return emConcat(emCborHead(2, val.length), val);
  if (typeof val === "string") {
    const utf8 = new TextEncoder().encode(val);
    return emConcat(emCborHead(3, utf8.length), utf8);
  }
  if (val instanceof Map) {
    const parts = [emCborHead(5, val.size)];
    for (const [k, v] of val.entries()) parts.push(emEncodeCbor(k), emEncodeCbor(v));
    return emConcat(...parts);
  }
  throw new Error(`Unsupported CBOR: ${typeof val}`);
}

function emToAsn1Int(bytes) {
  let i = 0;
  while (i < bytes.length - 1 && bytes[i] === 0) i++;
  const s = bytes.slice(i);
  return (s[0] & 0x80) !== 0 ? emConcat(Uint8Array.from([0x02, s.length + 1, 0x00]), s) : emConcat(Uint8Array.from([0x02, s.length]), s);
}

function emP1363ToDer(sig) {
  const body = emConcat(emToAsn1Int(sig.slice(0, sig.length / 2)), emToAsn1Int(sig.slice(sig.length / 2)));
  return emConcat(Uint8Array.from([0x30, body.length]), body);
}

async function setupUserWebAuthn({ handler, setUid, env, uid }) {
  setUid(uid);
  const regOpts = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      )
    ).json()
  ).options;
  const kp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const jwkPub = await crypto.subtle.exportKey("jwk", kp.publicKey);
  const credIdBytes = new TextEncoder().encode(`cred_em_${uid}`);
  const coseEs256 = new Map([
    [1, 2],
    [3, -7],
    [-1, 1],
    [-2, fromBase64Url(jwkPub.x)],
    [-3, fromBase64Url(jwkPub.y)]
  ]);
  const rpIdHash = await sha256Bytes("auth.etafaqna.app");
  const authData = emConcat(
    rpIdHash,
    Uint8Array.from([0x45]),
    new Uint8Array(4),
    new Uint8Array(16).fill(0x21),
    new Uint8Array([(credIdBytes.length >> 8) & 0xff, credIdBytes.length & 0xff]),
    credIdBytes,
    emEncodeCbor(coseEs256)
  );
  const attestationObject = emEncodeCbor(new Map([["fmt", "none"], ["attStmt", new Map()], ["authData", authData]]));
  const clientDataJSON = toBase64Url(
    new TextEncoder().encode(JSON.stringify({ type: "webauthn.create", challenge: regOpts.challenge, origin: "https://auth.etafaqna.app" }))
  );
  const credentialIdB64Url = toBase64Url(credIdBytes);
  const regRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ credential: { id: credentialIdB64Url, response: { clientDataJSON, attestationObject: toBase64Url(attestationObject) } } })
    }),
    env
  );
  assert.equal(regRes.status, 200);
  return { credentialIdB64Url, privateKey: kp.privateKey };
}

async function mintWebAuthnGrant({ handler, setUid, env, uid, cred, signCount, binding = undefined }) {
  setUid(uid);
  const authOpts = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      )
    ).json()
  ).options;
  const rpIdHash = await sha256Bytes("auth.etafaqna.app");
  const authData = new Uint8Array(37);
  authData.set(rpIdHash, 0);
  authData[32] = 0x05;
  authData[33] = (signCount >>> 24) & 0xff;
  authData[34] = (signCount >>> 16) & 0xff;
  authData[35] = (signCount >>> 8) & 0xff;
  authData[36] = signCount & 0xff;
  const clientBytes = new TextEncoder().encode(
    JSON.stringify({ type: "webauthn.get", challenge: authOpts.challenge, origin: "https://auth.etafaqna.app" })
  );
  const clientHash = await sha256Bytes(clientBytes);
  const rawSig = new Uint8Array(
    await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, cred.privateKey, emConcat(authData, clientHash))
  );
  const assertion = {
    id: cred.credentialIdB64Url,
    response: {
      clientDataJSON: toBase64Url(clientBytes),
      authenticatorData: toBase64Url(authData),
      signature: toBase64Url(emP1363ToDer(rawSig))
    }
  };
  const verRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion, ...(binding ? { binding } : {}) })
    }),
    env
  );
  assert.equal(verRes.status, 200);
  return (await verRes.json()).strongAuthGrantId;
}

function createTotpGrantMinter({ handler, setUid, getNow, setNow, env }) {
  const secrets = new Map();
  return async function mintTotpGrant(uid, binding = undefined, stepAdvance = true) {
    setUid(uid);
    let secret = secrets.get(uid);
    if (!secret) {
      const setupRes = await handler(
        new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }),
        env
      );
      assert.equal(setupRes.status, 200);
      secret = (await setupRes.json()).manualSecret;
      const step0 = Math.floor(getNow() / 1000 / 30);
      const confRes = await handler(
        new Request("https://auth.etafaqna.app/v1/totp/confirm", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: await computeTotpCodeForStep(secret, step0) })
        }),
        env
      );
      assert.equal(confRes.status, 200);
      secrets.set(uid, secret);
    }
    if (stepAdvance) {
      setNow(getNow() + 30_000);
    }
    const step = Math.floor(getNow() / 1000 / 30);
    const verRes = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: await computeTotpCodeForStep(secret, step), ...(binding ? { binding } : {}) })
      }),
      env
    );
    assert.equal(verRes.status, 200);
    return (await verRes.json()).strongAuthGrantId;
  };
}

beforeEach(async () => {
  await clearEmulatorDatabase();
});

const JOIN_CODE = "ABCDEFGHJKLMNPQRSTUVWXYZ";

async function seedInviteJoinFixture({ code = JOIN_CODE, inviteCreator = "alice_em_1", contractCode = JOIN_CODE, inviteStatus = "OPEN", contractContact = "", inviteContact = "", inviteChannel = "LINK" } = {}) {
  await seedEmulatorDoc("contracts/join_contract_1", {
    creatorId: { stringValue: "alice_em_1" },
    inviteCode: { stringValue: contractCode },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }] } },
    status: { stringValue: "DRAFT" },
    invitedPartyContact: { stringValue: contractContact },
    title: { stringValue: "Keep unchanged" }
  });
  await seedEmulatorDoc(`invites/${code}`, {
    contractId: { stringValue: "join_contract_1" },
    creatorId: { stringValue: inviteCreator },
    inviteChannel: { stringValue: inviteChannel },
    invitedContact: { stringValue: inviteContact },
    status: { stringValue: inviteStatus }
  });
}

function makeInviteJoinRequest(uid, inviteCode = JOIN_CODE) {
  return new Request("https://auth.etafaqna.app/v1/contracts/join", {
    method: "POST",
    headers: { Authorization: `Bearer uid:${uid}`, "Content-Type": "application/json" },
    body: JSON.stringify({ inviteCode })
  });
}

test("Real Firestore Emulator: security epoch invalidates a passkey registered after the reset query", async () => {
  await seedEmulatorDoc("users/epoch_alice", {
    userId: { stringValue: "epoch_alice" }, securityEpoch: { integerValue: "0" }
  });
  await seedEmulatorDoc("secureIdServerRecovery/epoch_alice", {
    uid: { stringValue: "epoch_alice" }, securityEpoch: { integerValue: "0" },
    generatedAtMs: { integerValue: "1000" }, codes: { arrayValue: { values: [
      { mapValue: { fields: { tag: { stringValue: "first" }, usedAtMs: { nullValue: null } } } },
      { mapValue: { fields: { tag: { stringValue: "second" }, usedAtMs: { nullValue: null } } } }
    ] } }
  });
  let insertedBetweenQueryAndReset = false;
  let store;
  const fetchImpl = async (url, init) => {
    const res = await fetch(url, init);
    if (String(url).endsWith(":runQuery") && !insertedBetweenQueryAndReset) {
      const snapshot = await res.json();
      insertedBetweenQueryAndReset = true;
      await store.saveCredential({ credentialId: "race-passkey", uid: "epoch_alice", label: "Race",
        rpId: "staging.example", active: true, createdAtMs: 1100, lastUsedAtMs: 1100 },
        { expectedSecurityEpoch: 0 });
      return Response.json(snapshot);
    }
    return res;
  };
  store = createFirestoreRestStore({ projectId: PROJECT_ID, databaseId: "(default)",
    apiOrigin: EMULATOR_ORIGIN, useEmulatorNoAuth: true, fetchImpl });
  const oldGrant = await store.createStrongAuthGrant({ grantId: "pre-reset-grant", uid: "epoch_alice",
    authMethod: "SERVER_TOTP", nowMs: 1000 });
  const reset = await store.executeRecoveryFactorResetTransaction("epoch_alice", {
    verifyPrimaryFn: async (item) => item.tag === "first",
    verifySecondaryFn: async (item) => item.tag === "second", nowMs: 2000
  });
  assert.equal(insertedBetweenQueryAndReset, true);
  assert.equal(reset.ok, true);
  assert.equal(await store.getSecurityEpoch("epoch_alice"), 1);
  assert.equal((await store.getCredential("race-passkey")).active, false);
  assert.equal((await store.listUserCredentials("epoch_alice", false)).length, 0);
  await assert.rejects(() => store.peekStrongAuthGrant({ grantId: oldGrant.grantId, uid: "epoch_alice",
    action: "TEST", nowMs: 2001 }), /SECURITY_EPOCH_STALE/);
  await assert.rejects(() => store.saveCredential({ credentialId: "late-passkey", uid: "epoch_alice", label: "Late",
    rpId: "staging.example", active: true, createdAtMs: 2100, lastUsedAtMs: 2100 },
    { expectedSecurityEpoch: 0 }), /SECURITY_EPOCH_STALE/);
  await assert.rejects(() => store.createStrongAuthGrant({ grantId: "late-grant", uid: "epoch_alice",
    authMethod: "WEBAUTHN_PASSKEY", credentialId: "race-passkey", expectedSecurityEpoch: 0, nowMs: 2100 }),
    /SECURITY_EPOCH_STALE/);
});

async function readEmulatorDoc(relPath) {
  const res = await fetch(`${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents/${relPath}`, {
    headers: { Authorization: "Bearer owner" }
  });
  assert.equal(res.status, 200);
  return res.json();
}

test("Real Firestore Emulator: invite join updates membership and closes invitation atomically", async () => {
  await seedInviteJoinFixture();
  const { handler, store } = makeHarness();
  const res = await handler(makeInviteJoinRequest("bob_em_2"), makeEnv());
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { contractId: "join_contract_1", alreadyMember: false });
  const storedContract = await store.getContract("join_contract_1");
  assert.deepEqual(storedContract.memberUids, ["alice_em_1", "bob_em_2"]);
  assert.equal(storedContract.status, "PENDING_APPROVALS");
  assert.equal(storedContract.title, "Keep unchanged");
  const invite = await readEmulatorDoc(`invites/${JOIN_CODE}`);
  assert.equal(invite.fields.status.stringValue, "CLOSED");
  const replay = await handler(makeInviteJoinRequest("bob_em_2"), makeEnv());
  assert.equal(replay.status, 200);
  assert.equal((await replay.json()).alreadyMember, true);
  assert.equal((await handler(makeInviteJoinRequest("carol_em_3"), makeEnv())).status, 404);
});

test("Real Firestore Emulator: forged creator and wrong invite code cannot grant membership", async () => {
  await seedInviteJoinFixture({ inviteCreator: "mallory_em_1" });
  const { handler, store } = makeHarness();
  const forged = await handler(makeInviteJoinRequest("mallory_em_1"), makeEnv());
  assert.equal(forged.status, 404);
  assert.deepEqual((await store.getContract("join_contract_1")).memberUids, ["alice_em_1"]);
  await seedInviteJoinFixture({ contractCode: "23456789ABCDEFGHJKLMNPQR" });
  const wrongCode = await handler(makeInviteJoinRequest("bob_em_2"), makeEnv());
  assert.equal(wrongCode.status, 404);
  assert.deepEqual((await store.getContract("join_contract_1")).memberUids, ["alice_em_1"]);
  assert.equal((await readEmulatorDoc(`invites/${JOIN_CODE}`)).fields.status.stringValue, "OPEN");
});

test("Real Firestore Emulator: parent recipient prevents invite downgrade and wrong recipient", async () => {
  await seedInviteJoinFixture({ contractContact: "person@example.com" });
  const { store } = makeHarness();
  await assert.rejects(() => store.joinContractByInvite({ inviteCode: JOIN_CODE, uid: "bob_em_2", nowMs: Date.now(), principal: {} }), /INVITE_INVALID_OR_UNAVAILABLE/);
  assert.deepEqual((await store.getContract("join_contract_1")).memberUids, ["alice_em_1"]);
  assert.equal((await readEmulatorDoc(`invites/${JOIN_CODE}`)).fields.status.stringValue, "OPEN");

  await seedInviteJoinFixture({ contractContact: "person@example.com", inviteContact: "other@example.com", inviteChannel: "EMAIL" });
  await assert.rejects(() => store.joinContractByInvite({ inviteCode: JOIN_CODE, uid: "bob_em_2", nowMs: Date.now(), principal: { email: "other@example.com", emailVerified: true } }), /INVITE_INVALID_OR_UNAVAILABLE/);
  assert.deepEqual((await store.getContract("join_contract_1")).memberUids, ["alice_em_1"]);

  await seedInviteJoinFixture({ contractContact: "PERSON@example.com", inviteContact: "person@example.com", inviteChannel: "EMAIL" });
  assert.deepEqual(await store.joinContractByInvite({ inviteCode: JOIN_CODE, uid: "bob_em_2", nowMs: Date.now(), principal: { email: "person@example.com", emailVerified: true } }), { contractId: "join_contract_1", alreadyMember: false });
  assert.equal((await readEmulatorDoc(`invites/${JOIN_CODE}`)).fields.status.stringValue, "CLOSED");
});

test("Real Firestore Emulator: concurrent invite join has at most one new member", async () => {
  await seedInviteJoinFixture();
  const { handler, store } = makeHarness();
  const responses = await Promise.all([
    handler(makeInviteJoinRequest("bob_em_2"), makeEnv()),
    handler(makeInviteJoinRequest("carol_em_3"), makeEnv())
  ]);
  const wins = responses.filter((res) => res.status === 200);
  assert.ok(wins.length <= 1, `more than one winner; statuses: ${responses.map((r) => r.status)}`);
  for (const response of responses) {
    if (![200, 404, 409].includes(response.status)) {
      const body = await response.clone().json().catch(() => ({}));
      const code = /^[A-Z_]{1,80}$/.test(body?.error) ? body.error : "UNKNOWN";
      assert.fail(`Unexpected invite join status ${response.status} (${code})`);
    }
  }
  let contract = await store.getContract("join_contract_1");
  if (wins.length === 0) {
    // Both attempts may exhaust retries during real contention. They must not
    // partially consume the invite, and a fresh retry can claim it afterward.
    assert.deepEqual(contract.memberUids, ["alice_em_1"]);
    assert.equal((await readEmulatorDoc(`invites/${JOIN_CODE}`)).fields.status.stringValue, "OPEN");
    const retry = await handler(makeInviteJoinRequest("bob_em_2"), makeEnv());
    assert.equal(retry.status, 200);
    contract = await store.getContract("join_contract_1");
  }
  assert.equal(contract.memberUids.length, 2);
  assert.equal(contract.memberUids.filter((uid) => ["bob_em_2", "carol_em_3"].includes(uid)).length, 1);
  assert.equal((await readEmulatorDoc(`invites/${JOIN_CODE}`)).fields.status.stringValue, "CLOSED");
});

async function readEmulatorGrantDoc(grantId) {
  const safeId = String(grantId).replace(/[^A-Za-z0-9._-]/g, (ch) => `_u${ch.charCodeAt(0).toString(16)}_`);
  const res = await fetch(
    `${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents/secureIdStrongAuthGrants/${safeId}`,
    {
      headers: { Authorization: "Bearer owner" }
    }
  );
  if (!res.ok) {
    throw new Error(`READ_GRANT_FAILED:${res.status}`);
  }
  const doc = await res.json();
  const fields = doc.fields || {};
  return {
    uid: fields.uid?.stringValue ?? null,
    usedAtMs: fields.usedAtMs?.integerValue ? Number(fields.usedAtMs.integerValue) : null,
    usedAction: fields.usedAction?.stringValue ?? null
  };
}

async function runParallelQrConsumeScenario(totalRequests) {
  assert.equal(totalRequests % 2, 0, "totalRequests must be even to split across Bob and Carol");
  const { store, handler, instr, setUid } = makeHarness();
  const env = makeEnv();

  await seedEmulatorDoc("contracts/c_em_qr", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: {
      arrayValue: {
        values: [
          { stringValue: "alice_em_1" },
          { stringValue: "bob_em_2" },
          { stringValue: "carol_em_3" }
        ]
      }
    },
    status: { stringValue: "PENDING_APPROVALS" },
    version: { integerValue: "1" },
    signatureCount: { integerValue: "0" }
  });

  setUid("alice_em_1");
  const createRes = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        purpose: "AGREEMENT_APPROVAL",
        targetContractId: "c_em_qr",
        ttlSeconds: 120
      })
    }),
    env
  );
  assert.equal(createRes.status, 200);
  const { token, challengeHash } = await createRes.json();

  const perUser = totalRequests / 2;
  const bobCred = await setupUserWebAuthn({ handler, setUid, env, uid: "bob_em_2" });
  const carolCred = await setupUserWebAuthn({ handler, setUid, env, uid: "carol_em_3" });
  const callersAndGrants = [];
  for (let i = 1; i <= perUser; i++) {
    callersAndGrants.push({
      uid: "bob_em_2",
      grantId: await mintWebAuthnGrant({
        handler,
        setUid,
        env,
        uid: "bob_em_2",
        cred: bobCred,
        signCount: i,
        binding: { action: "QR_CONSUME", challengeHash }
      })
    });
    callersAndGrants.push({
      uid: "carol_em_3",
      grantId: await mintWebAuthnGrant({
        handler,
        setUid,
        env,
        uid: "carol_em_3",
        cred: carolCred,
        signCount: i,
        binding: { action: "QR_CONSUME", challengeHash }
      })
    });
  }

  instr.resetCounters();
  const perRequestCounters = callersAndGrants.map(() => ({
    reads: 0,
    writes: 0,
    queries: 0,
    txBegins: 0,
    txCommits: 0,
    txRollbacks: 0,
    subrequests: 0
  }));

  const results = await Promise.allSettled(
    callersAndGrants.map(({ uid, grantId }, idx) =>
      requestCounterAls.run(perRequestCounters[idx], () =>
        handler(
          new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
            method: "POST",
            headers: {
              Authorization: `Bearer uid:${uid}`,
              "Content-Type": "application/json"
            },
            body: JSON.stringify({
              token,
              expectedPurpose: "AGREEMENT_APPROVAL",
              strongAuthGrantId: grantId
            })
          }),
          env
        )
      )
    )
  );
  const raceTotals = { ...instr.counters };

  const parsed = await Promise.all(
    results.map(async (r, idx) => {
      if (r.status !== "fulfilled") {
        return {
          idx,
          uid: callersAndGrants[idx].uid,
          grantId: callersAndGrants[idx].grantId,
          status: -1,
          counters: perRequestCounters[idx],
          body: { error: String(r.reason?.message || r.reason || "REJECTED") }
        };
      }
      let body = null;
      try {
        body = await r.value.json();
      } catch {
        body = null;
      }
      return {
        idx,
        uid: callersAndGrants[idx].uid,
        grantId: callersAndGrants[idx].grantId,
        status: r.value.status,
        counters: perRequestCounters[idx],
        body
      };
    })
  );

  const winners = parsed.filter((p) => p.status === 200);
  const losers = parsed.filter((p) => p.status !== 200);
  assert.equal(
    winners.length,
    1,
    `Expected strictly 1 QR consume winner for N=${totalRequests}, got ${winners.length}: ${JSON.stringify(parsed.map((p) => [p.status, p.body?.error]))}`
  );

  const loserBreakdown = {};
  for (const loser of losers) {
    const key = `${loser.status}:${loser.body?.error || "UNKNOWN"}`;
    loserBreakdown[key] = (loserBreakdown[key] || 0) + 1;
    assert.equal(loser.status, 409, `Expected 409 for loser, got ${key}`);
    assert.ok(
      loser.body?.error === "QR_NOT_ACTIVE" || loser.body?.error === "CONCURRENT_MODIFICATION_CONFLICT",
      `Unexpected 409 error code: ${key}`
    );
  }

  const winner = winners[0];
  assert.ok(winner.uid === "bob_em_2" || winner.uid === "carol_em_3");
  assert.equal(winner.body?.challenge?.status, "CONSUMED");
  assert.equal(winner.body?.challenge?.consumedByUid, winner.uid);

  // Verify no individual concurrent worker invocation came close to Cloudflare Workers Free 50-subrequest limit
  const allPerReqSubrequests = parsed.map((p) => p.counters.subrequests);
  const maxPerRequestSubrequests = Math.max(...allPerReqSubrequests);
  const minPerRequestSubrequests = Math.min(...allPerReqSubrequests);
  const avgPerRequestSubrequests = Number(
    (allPerReqSubrequests.reduce((acc, s) => acc + s, 0) / parsed.length).toFixed(2)
  );
  assert.ok(
    maxPerRequestSubrequests < 50,
    `Expected every concurrent request to remain strictly < 50 subrequests, max=${maxPerRequestSubrequests}`
  );

  // Verify persisted Firestore Emulator state (never rely on HTTP status alone)
  const persistedChallenge = await store.getQrChallenge(challengeHash);
  assert.equal(persistedChallenge?.status, "CONSUMED");
  assert.equal(persistedChallenge?.consumedByUid, winner.uid);

  const persistedGrants = await Promise.all(
    callersAndGrants.map(async ({ uid, grantId }) => ({
      uid,
      grantId,
      doc: await readEmulatorGrantDoc(grantId)
    }))
  );
  const usedGrants = persistedGrants.filter((g) => g.doc.usedAtMs !== null);
  const unusedGrants = persistedGrants.filter((g) => g.doc.usedAtMs === null);
  assert.equal(usedGrants.length, 1, `Expected strictly 1 used grant, got ${usedGrants.length}`);
  assert.equal(usedGrants[0].grantId, winner.grantId);
  assert.equal(usedGrants[0].doc.uid, winner.uid);
  assert.equal(usedGrants[0].doc.usedAction, "QR_CONSUME");
  assert.equal(unusedGrants.length, totalRequests - 1);

  console.log(
    `[QR_CONCURRENCY_RESULT] ${JSON.stringify({
      N: totalRequests,
      winners: winners.length,
      winnerRole: winner.uid,
      loserBreakdown,
      persistedChallengeStatus: persistedChallenge.status,
      usedGrantsCount: usedGrants.length,
      unusedGrantsCount: unusedGrants.length,
      winnerSubrequests: winner.counters,
      perRequestSubrequests: {
        min: minPerRequestSubrequests,
        avg: avgPerRequestSubrequests,
        max: maxPerRequestSubrequests
      },
      raceTotals
    })}`
  );
}

test("Real Firestore Emulator: 30 parallel QR challenge consume attempts allow strictly 1 winner and leave 29 grants unused", async () => {
  await runParallelQrConsumeScenario(30);
});

test("Real Firestore Emulator: 6 parallel QR challenge consume attempts allow strictly 1 winner and persist CONSUMED", async () => {
  await runParallelQrConsumeScenario(6);
});

test("Real Firestore Emulator: 16 parallel QR challenge consume attempts allow strictly 1 winner and persist CONSUMED", async () => {
  await runParallelQrConsumeScenario(16);
});

test("Real Firestore Emulator: 24 parallel QR challenge consume attempts allow strictly 1 winner and persist CONSUMED", async () => {
  await runParallelQrConsumeScenario(24);
});

test("Real Firestore Emulator: distinct Bob and Carol identities + cross-UID grant rejection (403 without tx retry or consumption)", async () => {
  const { store, handler, instr, setUid } = makeHarness();
  const env = makeEnv();

  await seedEmulatorDoc("contracts/c_em_qr", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: {
      arrayValue: {
        values: [
          { stringValue: "alice_em_1" },
          { stringValue: "bob_em_2" },
          { stringValue: "carol_em_3" }
        ]
      }
    },
    status: { stringValue: "PENDING_APPROVALS" },
    version: { integerValue: "1" },
    signatureCount: { integerValue: "0" }
  });

  setUid("alice_em_1");
  const c1Res = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ purpose: "AGREEMENT_APPROVAL", targetContractId: "c_em_qr", ttlSeconds: 120 })
    }),
    env
  );
  assert.equal(c1Res.status, 200);
  const ch1 = await c1Res.json();

  const c2Res = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ purpose: "AGREEMENT_APPROVAL", targetContractId: "c_em_qr", ttlSeconds: 120 })
    }),
    env
  );
  assert.equal(c2Res.status, 200);
  const ch2 = await c2Res.json();

  const bobCred = await setupUserWebAuthn({ handler, setUid, env, uid: "bob_em_2" });
  const carolCred = await setupUserWebAuthn({ handler, setUid, env, uid: "carol_em_3" });
  const carolGrantId = await mintWebAuthnGrant({
    handler,
    setUid,
    env,
    uid: "carol_em_3",
    cred: carolCred,
    signCount: 1,
    binding: { action: "QR_CONSUME", challengeHash: ch1.challengeHash }
  });
  const bobGrantId = await mintWebAuthnGrant({
    handler,
    setUid,
    env,
    uid: "bob_em_2",
    cred: bobCred,
    signCount: 1,
    binding: { action: "QR_CONSUME", challengeHash: ch2.challengeHash }
  });

  // 1. Bob presents Carol's grant under Bob's distinct Bearer uid:bob_em_2 -> must fail 403 immediately (0 retries)
  instr.resetCounters();
  const crossUidRes = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: "Bearer uid:bob_em_2",
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        token: ch1.token,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: carolGrantId
      })
    }),
    env
  );
  assert.equal(crossUidRes.status, 403);
  assert.equal((await crossUidRes.json()).error, "STRONG_AUTH_GRANT_INVALID_OR_FORBIDDEN");
  // Rate-limit tx (1 begin + 1 batchGet + 1 commit = 3) + 2 pre-reads (2) + consumeQrChallenge tx (1 begin + 1 batched :batchGet + 1 rollback = 3) = 8 subrequests
  assert.equal(instr.counters.txBegins, 2);
  assert.equal(instr.counters.txCommits, 1);
  assert.equal(instr.counters.txRollbacks, 1);
  assert.equal(instr.counters.reads, 4);
  assert.equal(instr.counters.subrequests, 8);

  // Carol's grant and challenge 1 must remain completely untouched
  assert.equal((await readEmulatorGrantDoc(carolGrantId)).usedAtMs, null);
  assert.equal((await store.getQrChallenge(ch1.challengeHash))?.status, "ACTIVE");

  // 2. Carol consumes challenge 1 with Carol's Bearer uid:carol_em_3 and Carol's grant -> succeeds
  const carolOk = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: "Bearer uid:carol_em_3",
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        token: ch1.token,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: carolGrantId
      })
    }),
    env
  );
  assert.equal(carolOk.status, 200);
  const persisted1 = await store.getQrChallenge(ch1.challengeHash);
  assert.equal(persisted1?.status, "CONSUMED");
  assert.equal(persisted1?.consumedByUid, "carol_em_3");

  // 3. Bob consumes challenge 2 with Bob's Bearer uid:bob_em_2 and Bob's grant -> succeeds
  const bobOk = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: "Bearer uid:bob_em_2",
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        token: ch2.token,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: bobGrantId
      })
    }),
    env
  );
  assert.equal(bobOk.status, 200);
  const persisted2 = await store.getQrChallenge(ch2.challengeHash);
  assert.equal(persisted2?.status, "CONSUMED");
  assert.equal(persisted2?.consumedByUid, "bob_em_2");
});

test("Real Firestore Emulator: 25 parallel same-step TOTP verifications allow at most 1 winner", async () => {
  const fixedNow = 1_700_000_030_000;
  const { handler, setUid, setNow } = makeHarness({ fixedNowMs: fixedNow });
  const env = makeEnv();
  setUid("alice_em_1");

  const setupRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/setup", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  assert.equal(setupRes.status, 200);
  const { manualSecret } = await setupRes.json();

  const step0 = Math.floor(fixedNow / 1000 / 30);
  const confirmCode = await computeTotpCodeForStep(manualSecret, step0);
  const confirmRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: confirmCode })
    }),
    env
  );
  assert.equal(confirmRes.status, 200);

  // Move to next step and fire 25 concurrent verify requests
  const nextNow = fixedNow + 30_000;
  setNow(nextNow);
  const code1 = await computeTotpCodeForStep(manualSecret, step0 + 1);
  const responses = await Promise.allSettled(
    Array.from({ length: 25 }, () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/totp/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: code1 })
        }),
        env
      )
    )
  );
  const statuses = responses.map((r) => (r.status === "fulfilled" ? r.value.status : -1));
  const winners = statuses.filter((s) => s === 200).length;
  assert.equal(winners, 1, `Expected strictly 1 TOTP replay winner, got ${winners}: ${JSON.stringify(statuses)}`);
});

test("Real Firestore Emulator: 30 parallel strongAuthGrantId replay attempts + 25 parallel recovery consume attempts enforce single-use atomicity", async () => {
  const { store, handler, setUid, getNow, setNow } = makeHarness({ fixedNowMs: 1_700_000_000_000 });
  const env = makeEnv();
  const mintTotpGrant = createTotpGrantMinter({ handler, setUid, getNow, setNow, env });

  const contractFields = {
    contractType: "PROMISSORY_NOTE",
    title: "عقد تزامن المحاكي",
    terms: "بنود العقد في اختبار المحاكي.",
    amount: 7500,
    currency: "جنيه",
    dueDate: "2027-02-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(contractFields);

  await seedEmulatorDoc("contracts/c_em_grant", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }, { stringValue: "bob_em_2" }] } },
    contractType: { stringValue: contractFields.contractType },
    title: { stringValue: contractFields.title },
    terms: { stringValue: contractFields.terms },
    amount: { doubleValue: contractFields.amount },
    currency: { stringValue: contractFields.currency },
    dueDate: { stringValue: contractFields.dueDate },
    version: { integerValue: "1" },
    attachmentHashes: { arrayValue: { values: [] } },
    snapshotHash: { stringValue: snapHash },
    status: { stringValue: "PENDING_APPROVALS" },
    signatureCount: { integerValue: "0" }
  });

  const singleGrant = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_em_grant",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("alice_em_1");
  const grantRace = await Promise.allSettled(
    Array.from({ length: 30 }, () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_em_grant/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: snapHash,
            expectedVersion: 1,
            strongAuthGrantId: singleGrant
          })
        }),
        env
      )
    )
  );
  const grantWinners = grantRace.filter((r) => r.status === "fulfilled" && r.value.status === 200).length;
  assert.equal(grantWinners, 1, `Expected strictly 1 winner for strongAuthGrantId replay, got ${grantWinners}`);

  // 25 parallel recovery consumes on the exact same recovery code -> at most 1 winner
  setUid("bob_em_2");
  const genRes = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/generate", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const { codes } = await genRes.json();
  const recoveryRace = await Promise.allSettled(
    Array.from({ length: 25 }, () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/recovery/consume", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: codes[3] })
        }),
        env
      )
    )
  );
  const recStatuses = recoveryRace.map((r) => (r.status === "fulfilled" ? r.value.status : -1));
  const recWinners = recStatuses.filter((s) => s === 200).length;
  assert.ok(recWinners <= 1, `Recovery code consumed more than once: ${JSON.stringify(recStatuses)}`);
  assert.ok(recStatuses.every((s) => [200, 403, 409, 429].includes(s)),
    `Unexpected recovery status: ${JSON.stringify(recStatuses)}`);
  let state = await store.getRecoveryState("bob_em_2");
  assert.equal(Boolean(state.codes[3].usedAtMs), recWinners === 1,
    "A zero-winner burst must not silently consume the recovery code");
  if (recWinners === 1) {
    const winner = recoveryRace.find((r) => r.status === "fulfilled" && r.value.status === 200);
    const winnerBody = await winner.value.json();
    assert.ok(winnerBody.strongAuthGrantId);
    assert.ok(await store.peekStrongAuthGrant({
      grantId: winnerBody.strongAuthGrantId, uid: "bob_em_2", action: "RECOVERY", nowMs: getNow()
    }));
  } else {
    // The local emulator can abort every transaction under a lock storm. Do not
    // bypass the rate limit: allow its ordinary 15-minute window to expire in
    // simulated time, then verify the exact same recovery code still works.
    setNow(getNow() + 15 * 60_000 + 1);
    const retry = await handler(
      new Request("https://auth.etafaqna.app/v1/recovery/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: codes[3] })
      }), env
    );
    assert.equal(retry.status, 200, "unused code must remain usable after the normal cooldown");
    const retryBody = await retry.json();
    assert.ok(retryBody.strongAuthGrantId);
    state = await store.getRecoveryState("bob_em_2");
    assert.ok(state.codes[3].usedAtMs);
    assert.ok(await store.peekStrongAuthGrant({
      grantId: retryBody.strongAuthGrantId, uid: "bob_em_2", action: "RECOVERY", nowMs: getNow()
    }));
  }
});

test("Real Firestore Emulator: concurrent sign + complete + WebAuthn revoke/usage race preserves integrity invariants", async () => {
  const { store, handler, setUid, getNow, setNow } = makeHarness({ fixedNowMs: 1_700_000_000_000 });
  const env = makeEnv();
  const mintTotpGrant = createTotpGrantMinter({ handler, setUid, getNow, setNow, env });

  const contractFields = {
    contractType: "SALE",
    title: "عقد بيع سيارة",
    terms: "يقر الطرفان بصحة شروط البيع.",
    amount: 250000,
    currency: "جنيه",
    dueDate: "2027-06-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(contractFields);
  const refCode = await generateAuthenticityRefCode("c_em_sign", snapHash);

  await seedEmulatorDoc("contracts/c_em_sign", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }, { stringValue: "bob_em_2" }] } },
    contractType: { stringValue: contractFields.contractType },
    title: { stringValue: contractFields.title },
    terms: { stringValue: contractFields.terms },
    amount: { doubleValue: contractFields.amount },
    currency: { stringValue: contractFields.currency },
    dueDate: { stringValue: contractFields.dueDate },
    version: { integerValue: "1" },
    attachmentHashes: { arrayValue: { values: [] } },
    snapshotHash: { stringValue: snapHash },
    authenticityRefCode: { stringValue: refCode },
    status: { stringValue: "PENDING_APPROVALS" },
    signatureCount: { integerValue: "0" }
  });

  // Approve both members first using SERVER_TOTP grants (RECOVERY_CODE is excluded)
  const aliceAppGrant = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_em_sign",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("alice_em_1");
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_em_sign/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: snapHash,
            expectedVersion: 1,
            strongAuthGrantId: aliceAppGrant
          })
        }),
        env
      )
    ).status,
    200
  );

  const bobAppGrant = await mintTotpGrant("bob_em_2", {
    action: "CONTRACT_APPROVE",
    targetId: "c_em_sign",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("bob_em_2");
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_em_sign/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: snapHash,
            expectedVersion: 1,
            strongAuthGrantId: bobAppGrant
          })
        }),
        env
      )
    ).status,
    200
  );

  // Fire duplicate Alice signs concurrently + Bob sign
  const aSign1 = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_em_sign",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const aSign2 = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_em_sign",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("alice_em_1");
  const aliceSignRace = await Promise.allSettled([
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_em_sign/sign", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          signatureSvgPath: "M 0 0 L 15 15",
          expectedSnapshotHash: snapHash,
          strongAuthGrantId: aSign1
        })
      }),
      env
    ),
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_em_sign/sign", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          signatureSvgPath: "M 0 0 L 15 15",
          expectedSnapshotHash: snapHash,
          strongAuthGrantId: aSign2
        })
      }),
      env
    )
  ]);
  const aliceSignOk = aliceSignRace.filter((r) => r.status === "fulfilled" && r.value.status === 200).length;
  assert.equal(aliceSignOk, 1, "Alice duplicate concurrent sign must allow strictly 1 signature");

  const bSign = await mintTotpGrant("bob_em_2", {
    action: "CONTRACT_SIGN",
    targetId: "c_em_sign",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("bob_em_2");
  const bobSignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_em_sign/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 5 5 L 30 30",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: bSign
      })
    }),
    env
  );
  assert.equal(bobSignRes.status, 200);
  const bobSignJson = await bobSignRes.json();
  assert.equal(bobSignJson.contractStatus, "SIGNED");
  assert.equal(bobSignJson.signatureCount, 2);

  // Concurrent revoke + updateCredentialUsage on WebAuthn credential -> ends revoked & refuses usage once revoked
  await store.saveCredential({
    credentialId: "cred_race_1",
    uid: "alice_em_1",
    label: "Race Key",
    rpId: "auth.etafaqna.app",
    publicKeyB64Url: "AQAB",
    coseAlg: -7,
    signCount: 1,
    backupEligible: false,
    active: true,
    createdAtMs: Date.now()
  });
  await Promise.allSettled([
    store.revokeCredential("cred_race_1", "alice_em_1", Date.now()),
    store.updateCredentialUsage("cred_race_1", "alice_em_1", 2, Date.now()),
    store.updateCredentialUsage("cred_race_1", "alice_em_1", 3, Date.now())
  ]);
  const credAfter = await store.getCredential("cred_race_1");
  assert.equal(credAfter.active, false);
  await assert.rejects(
    store.updateCredentialUsage("cred_race_1", "alice_em_1", 99, Date.now()),
    /UNKNOWN_OR_REVOKED_CREDENTIAL/
  );
});

test("Free-tier operational budget & 503 quota fail-closed benchmark against real Emulator store", async () => {
  const { handler, instr, setUid, getNow, setNow } = makeHarness({ fixedNowMs: 1_700_000_000_000 });
  const env = makeEnv();
  const mintTotpGrant = createTotpGrantMinter({ handler, setUid, getNow, setNow, env });

  const contractFields = {
    contractType: "GENERAL",
    title: "قياس أداء المستوى المجاني",
    terms: "بند قياس الأداء والموارد.",
    amount: 1000,
    currency: "جنيه",
    dueDate: "2027-03-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(contractFields);
  await seedEmulatorDoc("contracts/c_perf_1", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }, { stringValue: "bob_em_2" }] } },
    contractType: { stringValue: contractFields.contractType },
    title: { stringValue: contractFields.title },
    terms: { stringValue: contractFields.terms },
    amount: { doubleValue: contractFields.amount },
    currency: { stringValue: contractFields.currency },
    dueDate: { stringValue: contractFields.dueDate },
    version: { integerValue: "1" },
    attachmentHashes: { arrayValue: { values: [] } },
    snapshotHash: { stringValue: snapHash },
    status: { stringValue: "PENDING_APPROVALS" },
    signatureCount: { integerValue: "0" }
  });

  // Warm JS engine once outside measurement
  await handler(new Request("https://auth.etafaqna.app/health"), env);

  const metrics = [];

  async function measure(label, fn) {
    instr.resetCounters();
    const t0 = performance.now();
    const res = await fn();
    const wallMs = performance.now() - t0;
    metrics.push({
      flow: label,
      status: res.status,
      wallIncludingLocalEmulatorMs: Number(wallMs.toFixed(2)),
      ...instr.counters
    });
    assert.ok(instr.counters.subrequests <= 20, `${label} exceeded subrequest sanity cap: ${instr.counters.subrequests}`);
    return res;
  }

  setUid("alice_em_1");
  const recGenRes = await measure("recovery_generate", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/recovery/generate", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  );
  const { codes } = await recGenRes.json();

  const recConsRes = await measure("recovery_consume", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/recovery/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: codes[0] })
      }),
      env
    )
  );
  assert.equal(recConsRes.status, 200);

  const grant1 = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_perf_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("alice_em_1");
  const appRes = await measure("contract_approve", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_perf_1/approve", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          authMethod: "SERVER_TOTP",
          expectedSnapshotHash: snapHash,
          expectedVersion: 1,
          strongAuthGrantId: grant1
        })
      }),
      env
    )
  );
  assert.equal(appRes.status, 200);

  const grant2 = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_perf_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  setUid("alice_em_1");
  const signRes = await measure("contract_sign", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_perf_1/sign", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          signatureSvgPath: "M 0 0 L 20 20",
          expectedSnapshotHash: snapHash,
          strongAuthGrantId: grant2
        })
      }),
      env
    )
  );
  assert.equal(signRes.status, 200);

  const qrRes = await measure("qr_create", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "IN_PERSON_CONFIRMATION", targetContractId: "c_perf_1", ttlSeconds: 300 })
      }),
      env
    )
  );
  const { token: qrToken, challengeHash: qrHash } = await qrRes.json();

  const grantBob = await mintTotpGrant("bob_em_2", {
    action: "QR_CONSUME",
    challengeHash: qrHash
  });
  setUid("bob_em_2");
  const qrConsRes = await measure("qr_consume", () =>
    handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          token: qrToken,
          expectedPurpose: "IN_PERSON_CONFIRMATION",
          strongAuthGrantId: grantBob
        })
      }),
      env
    )
  );
  assert.equal(qrConsRes.status, 200);

  await measure("public_verify_html", () =>
    handler(new Request("https://auth.etafaqna.app/verify?ref=EC-PERF-0001"), env)
  );

  console.log("EMULATOR_BENCHMARK_METRICS:" + JSON.stringify(metrics));

  // Verify HTTP 503 fail-closed when Firestore returns 429 quota exceeded
  instr.setQuotaError(true);
  const degradedRes = await handler(
    new Request("https://auth.etafaqna.app/v1/authenticity/EC-1234-ABCD-5678"),
    env
  );
  assert.equal(degradedRes.status, 503);
  const degradedJson = await degradedRes.json();
  assert.equal(degradedJson.error, "FIRESTORE_QUOTA_OR_UNAVAILABLE_FAIL_CLOSED");
  assert.equal(degradedJson.failClosed, true);
});

test("Real Firestore Emulator: REST store enforces grant binding, blocks RECOVERY_CODE on contracts, and isolates v1->v2 re-signing", async () => {
  const { handler, setUid, getNow, setNow } = makeHarness({ fixedNowMs: 1_700_000_000_000 });
  const env = makeEnv();
  const mintTotpGrant = createTotpGrantMinter({ handler, setUid, getNow, setNow, env });

  const v1Fields = {
    contractType: "RENTAL",
    title: "عقد محاكي v1 إلى v2",
    terms: "يلتزم الطرفان بسداد الإيجار.",
    amount: 5500,
    currency: "جنيه",
    dueDate: "2027-07-01",
    version: 1,
    attachmentHashes: ["aaaa".repeat(16)]
  };
  const v1Hash = await computeCanonicalSnapshotHashV3(v1Fields);
  const refCode = await generateAuthenticityRefCode("c_em_v12", v1Hash);

  await seedEmulatorDoc("contracts/c_em_v12", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }, { stringValue: "bob_em_2" }] } },
    contractType: { stringValue: v1Fields.contractType },
    title: { stringValue: v1Fields.title },
    terms: { stringValue: v1Fields.terms },
    amount: { doubleValue: v1Fields.amount },
    currency: { stringValue: v1Fields.currency },
    dueDate: { stringValue: v1Fields.dueDate },
    version: { integerValue: "1" },
    attachmentHashes: { arrayValue: { values: [{ stringValue: "aaaa".repeat(16) }] } },
    snapshotHash: { stringValue: v1Hash },
    authenticityRefCode: { stringValue: refCode },
    status: { stringValue: "PENDING_APPROVALS" },
    signatureCount: { integerValue: "0" }
  });

  // 1. RECOVERY_CODE denied on /approve even with unbound recovery grant
  setUid("alice_em_1");
  const recCodes = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/generate", { method: "POST", headers: { Authorization: "Bearer tok" } }),
        env
      )
    ).json()
  ).codes;
  const recGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/consume", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: recCodes[0] })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;
  const recApproveRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "RECOVERY_CODE",
        expectedSnapshotHash: v1Hash,
        expectedVersion: 1,
        strongAuthGrantId: recGrant
      })
    }),
    env
  );
  assert.equal(recApproveRes.status, 403);
  assert.equal((await recApproveRes.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  // 2. Both Alice & Bob approve + sign v1 -> SIGNED (signatureCount=2)
  for (const uid of ["alice_em_1", "bob_em_2"]) {
    const gA = await mintTotpGrant(uid, {
      action: "CONTRACT_APPROVE",
      targetId: "c_em_v12",
      contractVersion: 1,
      snapshotHash: v1Hash
    });
    setUid(uid);
    assert.equal(
      (
        await handler(
          new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/approve", {
            method: "POST",
            headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
            body: JSON.stringify({
              authMethod: "SERVER_TOTP",
              expectedSnapshotHash: v1Hash,
              expectedVersion: 1,
              strongAuthGrantId: gA
            })
          }),
          env
        )
      ).status,
      200
    );

    const gS = await mintTotpGrant(uid, {
      action: "CONTRACT_SIGN",
      targetId: "c_em_v12",
      contractVersion: 1,
      snapshotHash: v1Hash
    });
    setUid(uid);
    assert.equal(
      (
        await handler(
          new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/sign", {
            method: "POST",
            headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
            body: JSON.stringify({
              signatureSvgPath: "M 0 0 L 15 15",
              expectedSnapshotHash: v1Hash,
              strongAuthGrantId: gS
            })
          }),
          env
        )
      ).status,
      200
    );
  }

  // 3. Bump contract to v2 in Firestore (simulating addAttachment)
  const v2Fields = { ...v1Fields, version: 2, attachmentHashes: ["aaaa".repeat(16), "bbbb".repeat(16)] };
  const v2Hash = await computeCanonicalSnapshotHashV3(v2Fields);
  await seedEmulatorDoc("contracts/c_em_v12", {
    creatorId: { stringValue: "alice_em_1" },
    memberUids: { arrayValue: { values: [{ stringValue: "alice_em_1" }, { stringValue: "bob_em_2" }] } },
    contractType: { stringValue: v2Fields.contractType },
    title: { stringValue: v2Fields.title },
    terms: { stringValue: v2Fields.terms },
    amount: { doubleValue: v2Fields.amount },
    currency: { stringValue: v2Fields.currency },
    dueDate: { stringValue: v2Fields.dueDate },
    version: { integerValue: "2" },
    attachmentHashes: { arrayValue: { values: [{ stringValue: "aaaa".repeat(16) }, { stringValue: "bbbb".repeat(16) }] } },
    snapshotHash: { stringValue: v2Hash },
    authenticityRefCode: { stringValue: refCode },
    status: { stringValue: "PENDING_APPROVALS" },
    signatureCount: { integerValue: "0" }
  });

  // Alice re-approves & re-signs v2 -> signatureCount MUST be 1, contractStatus MUST stay PENDING_APPROVALS
  const aV2App = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_em_v12",
    contractVersion: 2,
    snapshotHash: v2Hash
  });
  setUid("alice_em_1");
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: v2Hash,
            expectedVersion: 2,
            strongAuthGrantId: aV2App
          })
        }),
        env
      )
    ).status,
    200
  );
  const aV2Sign = await mintTotpGrant("alice_em_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_em_v12",
    contractVersion: 2,
    snapshotHash: v2Hash
  });
  setUid("alice_em_1");
  const aV2SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 20 20",
        expectedSnapshotHash: v2Hash,
        strongAuthGrantId: aV2Sign
      })
    }),
    env
  );
  assert.equal(aV2SignRes.status, 200);
  const aV2Json = await aV2SignRes.json();
  assert.equal(aV2Json.signatureCount, 1);
  assert.equal(aV2Json.contractStatus, "PENDING_APPROVALS");

  // Bob re-approves & re-signs v2 -> signatureCount = 2, SIGNED
  const bV2App = await mintTotpGrant("bob_em_2", {
    action: "CONTRACT_APPROVE",
    targetId: "c_em_v12",
    contractVersion: 2,
    snapshotHash: v2Hash
  });
  setUid("bob_em_2");
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: v2Hash,
            expectedVersion: 2,
            strongAuthGrantId: bV2App
          })
        }),
        env
      )
    ).status,
    200
  );
  const bV2Sign = await mintTotpGrant("bob_em_2", {
    action: "CONTRACT_SIGN",
    targetId: "c_em_v12",
    contractVersion: 2,
    snapshotHash: v2Hash
  });
  setUid("bob_em_2");
  const bV2SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_em_v12/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 2 2 L 22 22",
        expectedSnapshotHash: v2Hash,
        strongAuthGrantId: bV2Sign
      })
    }),
    env
  );
  assert.equal(bV2SignRes.status, 200);
  const bV2Json = await bV2SignRes.json();
  assert.equal(bV2Json.signatureCount, 2);
  assert.equal(bV2Json.contractStatus, "SIGNED");

  // Confirm historical v1 signature doc remains intact alongside v2 signature doc
  const getDocRes = await fetch(
    `${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents/contracts/c_em_v12/signatures/alice_em_1`,
    { headers: { Authorization: "Bearer owner" } }
  );
  assert.equal(getDocRes.status, 200);
  const getV1Json = await getDocRes.json();
  assert.equal(Number(getV1Json.fields?.contractVersion?.integerValue), 1);
  assert.equal(getV1Json.fields?.contractHashAtSigning?.stringValue, v1Hash);

  const getV2DocRes = await fetch(
    `${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents/contracts/c_em_v12/signatures/alice_em_1_v2`,
    { headers: { Authorization: "Bearer owner" } }
  );
  assert.equal(getV2DocRes.status, 200);
  const getV2Json = await getV2DocRes.json();
  assert.equal(Number(getV2Json.fields?.contractVersion?.integerValue), 2);
  assert.equal(getV2Json.fields?.contractHashAtSigning?.stringValue, v2Hash);
});

test("Real Firestore Emulator: atomic 2-code recovery reset revokes active factors, deletes TOTP, and enforces 24h hold", async () => {
  const { store, handler, setUid, getNow, setNow } = makeHarness({ fixedNowMs: 1_700_000_000_000 });
  const env = makeEnv();

  setUid("alice_em_reset");
  const codes = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/generate", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      )
    ).json()
  ).codes;
  await store.saveCredential({
    credentialId: "cred_reset_em_1",
    uid: "alice_em_reset",
    label: "Lost Key",
    rpId: "auth.etafaqna.app",
    publicKeyB64Url: "AQAB",
    coseAlg: -7,
    signCount: 1,
    backupEligible: false,
    active: true,
    createdAtMs: getNow()
  });

  const resetRes = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/reset-factors", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ primaryCode: codes[0], secondaryCode: codes[1] })
    }),
    env
  );
  assert.equal(resetRes.status, 200);
  const resetJson = await resetRes.json();
  assert.equal(resetJson.reset, true);
  assert.equal(resetJson.revokedCredentialCount, 1);
  assert.equal(resetJson.remainingRecoveryCount, 6);
  const credAfter = await store.getCredential("cred_reset_em_1");
  assert.equal(credAfter.active, false);
  const profileAfter = await store.getUserProfile("alice_em_reset");
  assert.equal(profileAfter.recoveryHoldUntilMs, getNow() + 24 * 60 * 60 * 1000);
});

test("Real Firestore Emulator: commit 409 ABORTED terminates the transaction server-side without leaving locks or needing rollback before retry", async () => {
  const base = `${EMULATOR_ORIGIN}/v1/projects/${PROJECT_ID}/databases/(default)/documents`;
  const docName = `projects/${PROJECT_ID}/databases/(default)/documents/txLifecycleProbe/doc1`;
  const h = { Authorization: "Bearer owner", "Content-Type": "application/json" };

  await seedEmulatorDoc("txLifecycleProbe/doc1", { v: { integerValue: "1" } });

  // 1. txA reads doc1 (holds read-write lock in Emulator)
  const beginARes = await fetch(`${base}:beginTransaction`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ options: { readWrite: {} } })
  });
  assert.equal(beginARes.status, 200);
  const { transaction: txA } = await beginARes.json();
  const readARes = await fetch(`${base}:batchGet`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ documents: [docName], transaction: txA })
  });
  assert.equal(readARes.status, 200);

  // 2. txB reads concurrently and attempts :commit -> receives 409 ABORTED
  const beginBRes = await fetch(`${base}:beginTransaction`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ options: { readWrite: {} } })
  });
  assert.equal(beginBRes.status, 200);
  const { transaction: txB } = await beginBRes.json();
  const readBRes = await fetch(`${base}:batchGet`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ documents: [docName], transaction: txB })
  });
  assert.equal(readBRes.status, 200);

  const commitB1 = await fetch(`${base}:commit`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({
      transaction: txB,
      writes: [{ update: { name: docName, fields: { v: { integerValue: "2" } } } }]
    })
  });
  assert.equal(commitB1.status, 409);
  const commitB1Body = await commitB1.json();
  assert.equal(commitB1Body?.error?.status, "ABORTED");

  // 3. Complete txA cleanly
  const commitA = await fetch(`${base}:commit`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({
      transaction: txA,
      writes: [{ update: { name: docName, fields: { v: { integerValue: "3" } } } }]
    })
  });
  assert.equal(commitA.status, 200);

  // 4. Confirm txB is ALREADY closed/invalidated server-side (cannot read or commit again)
  const batchGetAfter409 = await fetch(`${base}:batchGet`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ documents: [docName], transaction: txB })
  });
  assert.equal(batchGetAfter409.status, 409);
  const batchGetErr = await batchGetAfter409.json();
  assert.match(String(batchGetErr?.error?.message || ""), /expired or is no longer valid/i);

  const commitB2After409 = await fetch(`${base}:commit`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({
      transaction: txB,
      writes: [{ update: { name: docName, fields: { v: { integerValue: "4" } } } }]
    })
  });
  assert.equal(commitB2After409.status, 409);
  const commitB2Err = await commitB2After409.json();
  assert.match(String(commitB2Err?.error?.message || ""), /expired or is no longer valid/i);

  // 5. A fresh retry transaction succeeds cleanly without calling :rollback on txB
  const beginRetry = await fetch(`${base}:beginTransaction`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({ options: { readWrite: {} } })
  });
  assert.equal(beginRetry.status, 200);
  const { transaction: txRetry } = await beginRetry.json();
  assert.equal(
    (
      await fetch(`${base}:batchGet`, {
        method: "POST",
        headers: h,
        body: JSON.stringify({ documents: [docName], transaction: txRetry })
      })
    ).status,
    200
  );
  const commitRetry = await fetch(`${base}:commit`, {
    method: "POST",
    headers: h,
    body: JSON.stringify({
      transaction: txRetry,
      writes: [{ update: { name: docName, fields: { v: { integerValue: "5" } } } }]
    })
  });
  assert.equal(commitRetry.status, 200);
});



test("Real Firestore Emulator: concurrent cross-contract authenticity reference claims preserve one owner", async () => {
  const { store } = makeHarness();
  const ref = "EC-LEGACY-RACE";
  const attempts = await Promise.allSettled([
    store.saveAuthenticityProof(ref, { refCode: ref, contractId: "owner-a", status: "SIGNED" }),
    store.saveAuthenticityProof(ref, { refCode: ref, contractId: "owner-b", status: "SIGNED" })
  ]);
  assert.equal(attempts.filter(r => r.status === "fulfilled").length, 1);
  assert.equal(attempts.filter(r => r.status === "rejected" && r.reason.message === "AUTHENTICITY_REFERENCE_CONFLICT").length, 1);
  const owner = (await store.getAuthenticityProof(ref)).contractId;
  await store.saveAuthenticityProof(ref, { refCode: ref, contractId: owner, status: "COMPLETED" });
  assert.equal((await store.getAuthenticityProof(ref)).status, "COMPLETED");
});
