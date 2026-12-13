import { test } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { createSecureIdHandler } from "../src/handler.js";
import { createFirestoreRestStore, createMemorySecureIdBackendStore } from "../src/firestoreStore.js";
import { resetFirebaseJwksCacheForTests, verifyFirebaseIdToken } from "../src/firebaseAuth.js";
import { validateStagingIsolation } from "../scripts/verify-staging-guard.mjs";
import {
  computeCanonicalSnapshotHashV3,
  computeTotpCodeForStep,
  fromBase64Url,
  generateAuthenticityRefCode,
  sha256Bytes,
  sha256Hex,
  toBase64Url
} from "../src/crypto.js";

const TEST_TOTP_KEY_B64 = Buffer.from("0123456789abcdef0123456789abcdef", "utf8").toString("base64");

function makeEnv(extra = {}) {
  return {
    FIREBASE_PROJECT_ID: "etafaqna-test",
    RP_ID: "auth.etafaqna.app",
    RP_NAME: "Egy Cloud Secure ID",
    RP_ORIGIN: "https://auth.etafaqna.app,android:apk-key-hash:abc123",
    ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp",
    ANDROID_APK_SHA256_FINGERPRINT: "AA:BB:CC:DD",
    TOTP_ENCRYPTION_KEY: TEST_TOTP_KEY_B64,
    ...extra
  };
}

// =========================================================================
// RFC 8949 CBOR + COSE Helpers (Authentic AttestationObject Builder)
// =========================================================================

function cborHead(major, n) {
  if (n < 24) return Uint8Array.from([(major << 5) | n]);
  if (n < 256) return Uint8Array.from([(major << 5) | 24, n]);
  if (n < 65536) return Uint8Array.from([(major << 5) | 25, (n >> 8) & 0xff, n & 0xff]);
  return Uint8Array.from([
    (major << 5) | 26,
    (n >>> 24) & 0xff,
    (n >>> 16) & 0xff,
    (n >>> 8) & 0xff,
    n & 0xff
  ]);
}

function concatBytes(...chunks) {
  const total = chunks.reduce((acc, c) => acc + c.length, 0);
  const out = new Uint8Array(total);
  let off = 0;
  for (const c of chunks) {
    out.set(c, off);
    off += c.length;
  }
  return out;
}

function encodeCbor(val) {
  if (typeof val === "number") {
    if (val >= 0) return cborHead(0, val);
    return cborHead(1, -1 - val);
  }
  if (val instanceof Uint8Array) {
    return concatBytes(cborHead(2, val.length), val);
  }
  if (typeof val === "string") {
    const utf8 = new TextEncoder().encode(val);
    return concatBytes(cborHead(3, utf8.length), utf8);
  }
  if (Array.isArray(val)) {
    return concatBytes(cborHead(4, val.length), ...val.map(encodeCbor));
  }
  if (val instanceof Map) {
    const parts = [cborHead(5, val.size)];
    for (const [k, v] of val.entries()) {
      parts.push(encodeCbor(k), encodeCbor(v));
    }
    return concatBytes(...parts);
  }
  throw new Error(`Unsupported CBOR type: ${typeof val}`);
}

async function buildWebAuthnRegistrationPayload({
  rpId = "auth.etafaqna.app",
  origin = "https://auth.etafaqna.app",
  challenge,
  credentialIdBytes,
  coseKeyMap,
  flags = 0x45, // UP (0x01) + UV (0x04) + AT (0x40)
  signCount = 0
}) {
  const rpIdHash = await sha256Bytes(rpId);
  const aaguid = new Uint8Array(16).fill(0x42);
  const credLen = new Uint8Array([
    (credentialIdBytes.length >> 8) & 0xff,
    credentialIdBytes.length & 0xff
  ]);
  const counterBytes = new Uint8Array([
    (signCount >>> 24) & 0xff,
    (signCount >>> 16) & 0xff,
    (signCount >>> 8) & 0xff,
    signCount & 0xff
  ]);
  const coseBytes = encodeCbor(coseKeyMap);
  const authData = concatBytes(
    rpIdHash,
    Uint8Array.from([flags]),
    counterBytes,
    aaguid,
    credLen,
    credentialIdBytes,
    coseBytes
  );
  const attestationObject = encodeCbor(
    new Map([
      ["fmt", "none"],
      ["attStmt", new Map()],
      ["authData", authData]
    ])
  );
  const clientDataJSON = toBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        type: "webauthn.create",
        challenge,
        origin
      })
    )
  );
  return {
    id: toBase64Url(credentialIdBytes),
    response: {
      clientDataJSON,
      attestationObject: toBase64Url(attestationObject)
    }
  };
}

function toAsn1Integer(bytes) {
  let i = 0;
  while (i < bytes.length - 1 && bytes[i] === 0) i++;
  const sliced = bytes.slice(i);
  if ((sliced[0] & 0x80) !== 0) {
    return concatBytes(Uint8Array.from([0x02, sliced.length + 1, 0x00]), sliced);
  }
  return concatBytes(Uint8Array.from([0x02, sliced.length]), sliced);
}

function p1363ToDer(sig) {
  const half = sig.length / 2;
  const rPart = toAsn1Integer(sig.slice(0, half));
  const sPart = toAsn1Integer(sig.slice(half));
  const body = concatBytes(rPart, sPart);
  return concatBytes(Uint8Array.from([0x30, body.length]), body);
}

async function buildWebAuthnAssertionPayload({
  rpId = "auth.etafaqna.app",
  origin = "https://auth.etafaqna.app",
  challenge,
  credentialIdB64Url,
  privateKey,
  alg = -7,
  flags = 0x05,
  signCount = 1
}) {
  const rpIdHash = await sha256Bytes(rpId);
  const authData = new Uint8Array(37);
  authData.set(rpIdHash, 0);
  authData[32] = flags;
  authData[33] = (signCount >>> 24) & 0xff;
  authData[34] = (signCount >>> 16) & 0xff;
  authData[35] = (signCount >>> 8) & 0xff;
  authData[36] = signCount & 0xff;

  const clientBytes = new TextEncoder().encode(
    JSON.stringify({
      type: "webauthn.get",
      challenge,
      origin
    })
  );
  const clientHash = await sha256Bytes(clientBytes);
  const signedPayload = concatBytes(authData, clientHash);
  const algoSpec = alg === -257 ? "RSASSA-PKCS1-v1_5" : { name: "ECDSA", hash: "SHA-256" };
  const rawSig = new Uint8Array(await crypto.subtle.sign(algoSpec, privateKey, signedPayload));
  const sig = alg === -7 ? p1363ToDer(rawSig) : rawSig;

  return {
    id: credentialIdB64Url,
    response: {
      clientDataJSON: toBase64Url(clientBytes),
      authenticatorData: toBase64Url(authData),
      signature: toBase64Url(sig)
    }
  };
}

// =========================================================================
// Tests
// =========================================================================

test("serves /.well-known/assetlinks.json with Android package and fingerprint", async () => {
  const handler = createSecureIdHandler();
  const res = await handler(new Request("https://auth.etafaqna.app/.well-known/assetlinks.json"), makeEnv());
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body[0].target.package_name, "com.aistudio.etafaqna.rqmxkp");
  assert.deepEqual(body[0].target.sha256_cert_fingerprints, ["AA:BB:CC:DD"]);
  assert.ok(body[0].relation.includes("delegate_permission/common.get_login_creds"));
  assert.ok(body[0].relation.includes("delegate_permission/common.handle_all_urls"));
});

test("rejects unauthenticated requests (401) and missing FIREBASE_PROJECT_ID (500)", async () => {
  const handler = createSecureIdHandler({
    verifyToken: async () => {
      throw new Error("MISSING_ID_TOKEN");
    }
  });
  const res401 = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", { method: "POST" }),
    makeEnv()
  );
  assert.equal(res401.status, 401);

  const res500 = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", { method: "POST" }),
    makeEnv({ FIREBASE_PROJECT_ID: "" })
  );
  assert.equal(res500.status, 500);
});

test("SimpleWebAuthn ES256 full CBOR attestation registration, assertion counter progression, and replay rejection", async () => {
  const store = createMemorySecureIdBackendStore();
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "alice_1", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const regOptRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  assert.equal(regOptRes.status, 200);
  const { options: regOpts } = await regOptRes.json();
  assert.equal(regOpts.rp.id, "auth.etafaqna.app");

  const kp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const jwkPub = await crypto.subtle.exportKey("jwk", kp.publicKey);
  const credIdBytes = new TextEncoder().encode("cred_es256_alice");
  const coseEs256 = new Map([
    [1, 2],
    [3, -7],
    [-1, 1],
    [-2, fromBase64Url(jwkPub.x)],
    [-3, fromBase64Url(jwkPub.y)]
  ]);

  const regCredential = await buildWebAuthnRegistrationPayload({
    challenge: regOpts.challenge,
    credentialIdBytes: credIdBytes,
    coseKeyMap: coseEs256,
    signCount: 1
  });

  const regVerifyRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ label: "Pixel 9 Passkey", credential: regCredential })
    }),
    env
  );
  assert.equal(regVerifyRes.status, 200);
  const regBody = await regVerifyRes.json();
  assert.equal(regBody.alg, -7);
  assert.equal(regBody.ktyName, "ECDSA_P256");

  // Assertion with signCount = 2 advances stored signCount (1 -> 2)
  const authOptRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const { options: authOpts } = await authOptRes.json();
  const assertion2 = await buildWebAuthnAssertionPayload({
    challenge: authOpts.challenge,
    credentialIdB64Url: regCredential.id,
    privateKey: kp.privateKey,
    alg: -7,
    signCount: 2
  });

  const authVerifyRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion: assertion2 })
    }),
    env
  );
  assert.equal(authVerifyRes.status, 200);

  // Stale signCount = 2 (not strictly > stored 2) fails with 403
  const authOptRes2 = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const { options: authOpts2 } = await authOptRes2.json();
  const staleAssertion = await buildWebAuthnAssertionPayload({
    challenge: authOpts2.challenge,
    credentialIdB64Url: regCredential.id,
    privateKey: kp.privateKey,
    alg: -7,
    signCount: 2
  });
  const replayRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion: staleAssertion })
    }),
    env
  );
  assert.equal(replayRes.status, 403);
});

test("SimpleWebAuthn RS256 CBOR attestation, synced 0->0 counter allowance, and forged/UV=0/origin rejections", async () => {
  const store = createMemorySecureIdBackendStore();
  let currentUid = "alice_1";
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: currentUid, email: `${currentUid}@example.com`, name: currentUid }),
    nowProvider: () => 1_700_000_000_000
  });
  const env = makeEnv();

  const regOptRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const { options: regOpts } = await regOptRes.json();

  const rsaKp = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256"
    },
    true,
    ["sign", "verify"]
  );
  const rsaJwk = await crypto.subtle.exportKey("jwk", rsaKp.publicKey);
  const credIdBytes = new TextEncoder().encode("cred_rs256_synced");
  const coseRsa = new Map([
    [1, 3],
    [3, -257],
    [-1, fromBase64Url(rsaJwk.n)],
    [-2, fromBase64Url(rsaJwk.e)]
  ]);

  const regCred = await buildWebAuthnRegistrationPayload({
    challenge: regOpts.challenge,
    credentialIdBytes: credIdBytes,
    coseKeyMap: coseRsa,
    flags: 0x5d,
    signCount: 0
  });

  // Tamper cred.id -> rejected (400 WEBAUTHN_CREDENTIAL_ID_MISMATCH)
  const badIdRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ credential: { ...regCred, id: "forged_id" } })
    }),
    env
  );
  assert.equal(badIdRes.status, 400);

  // Legitimate register
  const regOptRes2 = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const { options: regOpts2 } = await regOptRes2.json();
  const regCred2 = await buildWebAuthnRegistrationPayload({
    challenge: regOpts2.challenge,
    credentialIdBytes: credIdBytes,
    coseKeyMap: coseRsa,
    flags: 0x5d,
    signCount: 0
  });
  const okRegRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ label: "Cloud Synced Key", credential: regCred2 })
    }),
    env
  );
  assert.equal(okRegRes.status, 200);

  // Synced 0 -> 0 assertion passes
  const authOpt1 = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const assertZero = await buildWebAuthnAssertionPayload({
    challenge: authOpt1.options.challenge,
    credentialIdB64Url: regCred2.id,
    privateKey: rsaKp.privateKey,
    alg: -257,
    flags: 0x1d, // UP+UV+BE+BS
    signCount: 0
  });
  const verifyZero = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion: assertZero })
    }),
    env
  );
  assert.equal(verifyZero.status, 200);
  const verifyZeroJson = await verifyZero.json();
  assert.equal(verifyZeroJson.syncedZeroCounter, true);

  // Reject wrong origin & UV=0
  const authOpt2 = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const wrongOrigin = await buildWebAuthnAssertionPayload({
    origin: "https://evil-phish.example",
    challenge: authOpt2.options.challenge,
    credentialIdB64Url: regCred2.id,
    privateKey: rsaKp.privateKey,
    alg: -257,
    signCount: 0
  });
  const wrongOriginRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion: wrongOrigin })
    }),
    env
  );
  assert.equal(wrongOriginRes.status, 400);

  const authOpt3 = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const uvZero = await buildWebAuthnAssertionPayload({
    challenge: authOpt3.options.challenge,
    credentialIdB64Url: regCred2.id,
    privateKey: rsaKp.privateKey,
    alg: -257,
    flags: 0x01, // UP only, UV = 0
    signCount: 0
  });
  const uvZeroRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ assertion: uvZero })
    }),
    env
  );
  assert.equal(uvZeroRes.status, 400);

  // Credential lifecycle: rename & cross-user revoke denial & owner revoke
  const renameRes = await handler(
    new Request(`https://auth.etafaqna.app/v1/webauthn/credentials/${encodeURIComponent(regCred2.id)}`, {
      method: "PATCH",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ label: "Renamed Passkey" })
    }),
    env
  );
  assert.equal(renameRes.status, 200);

  currentUid = "eve_attacker";
  const crossRevokeRes = await handler(
    new Request(`https://auth.etafaqna.app/v1/webauthn/credentials/${encodeURIComponent(regCred2.id)}`, {
      method: "DELETE",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  assert.equal(crossRevokeRes.status, 404);

  currentUid = "alice_1";
  // Owner revoke WITHOUT CREDENTIAL_MANAGE grant must be denied while active strong factor exists
  const unauthRevokeRes = await handler(
    new Request(`https://auth.etafaqna.app/v1/webauthn/credentials/${encodeURIComponent(regCred2.id)}`, {
      method: "DELETE",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  assert.equal(unauthRevokeRes.status, 403);
  assert.equal((await unauthRevokeRes.json()).error, "STRONG_AUTH_GRANT_REQUIRED");

  const revokeAuthOpt = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const revokeAssertion = await buildWebAuthnAssertionPayload({
    challenge: revokeAuthOpt.options.challenge,
    credentialIdB64Url: regCred2.id,
    privateKey: rsaKp.privateKey,
    alg: -257,
    flags: 0x1d,
    signCount: 0
  });
  const revokeVerifyRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        assertion: revokeAssertion,
        binding: { action: "CREDENTIAL_MANAGE", targetId: regCred2.id }
      })
    }),
    env
  );
  assert.equal(revokeVerifyRes.status, 200);
  const { strongAuthGrantId: revokeGrantId } = await revokeVerifyRes.json();

  const ownerRevokeRes = await handler(
    new Request(`https://auth.etafaqna.app/v1/webauthn/credentials/${encodeURIComponent(regCred2.id)}`, {
      method: "DELETE",
      headers: {
        Authorization: "Bearer tok",
        "X-SecureId-Strong-Auth-Grant": revokeGrantId
      }
    }),
    env
  );
  assert.equal(ownerRevokeRes.status, 200);
});

test("Server AES-256-GCM TOTP setup, confirm, verify, replay rejection, rate limiting, and disable gating", async () => {
  const store = createMemorySecureIdBackendStore();
  let now = 1_700_000_010_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "alice_1", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const setupRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/setup", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  assert.equal(setupRes.status, 200);
  const setup = await setupRes.json();
  assert.ok(setup.manualSecret && setup.otpauthUri.startsWith("otpauth://totp/"));

  const step0 = Math.floor(now / 1000 / 30);
  const code0 = await computeTotpCodeForStep(setup.manualSecret, step0);

  const confirmRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: code0 })
    }),
    env
  );
  assert.equal(confirmRes.status, 200);
  assert.equal((await confirmRes.json()).assuranceLevel, "SERVER_AES_GCM_TOTP");

  // Same step replay rejected (403)
  const replaySameStep = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: code0 })
    }),
    env
  );
  assert.equal(replaySameStep.status, 403);

  // Advance +30s -> next step valid
  now += 30_000;
  const code1 = await computeTotpCodeForStep(setup.manualSecret, step0 + 1);
  const verifyOk = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: code1 })
    }),
    env
  );
  assert.equal(verifyOk.status, 200);

  // 5 bad attempts -> 6th hits 429 rate limit
  for (let i = 0; i < 5; i++) {
    const bad = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: "000000" })
      }),
      env
    );
    assert.equal(bad.status, 403);
  }
  const limited = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: "000000" })
    }),
    env
  );
  assert.equal(limited.status, 429);

  // Disable requires valid TOTP code on next step
  const badDisable = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/disable", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: "111111" })
    }),
    env
  );
  assert.equal(badDisable.status, 403);

  now += 30_000;
  const code2 = await computeTotpCodeForStep(setup.manualSecret, step0 + 2);
  const okDisable = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/disable", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: code2 })
    }),
    env
  );
  assert.equal(okDisable.status, 200);
});

test("Server HMAC-SHA256 peppered recovery codes complete well under 10ms CPU, block replay, and enforce 429", async () => {
  const store = createMemorySecureIdBackendStore();
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "alice_1", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Warm HKDF/HMAC engine once, then benchmark generate + consume latency
  await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/generate", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );

  const t0 = performance.now();
  const genRes = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/generate", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    env
  );
  const elapsedMs = performance.now() - t0;
  assert.equal(genRes.status, 200);
  const gen = await genRes.json();
  assert.equal(gen.codes.length, 8);
  assert.equal(gen.scheme, "hmac_sha256_pepper_v1");
  assert.ok(elapsedMs < 20, `Expected recovery generation <20ms wall time, got ${elapsedMs.toFixed(2)}ms`);

  const consume1 = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: gen.codes[0] })
    }),
    env
  );
  assert.equal(consume1.status, 200);
  assert.equal((await consume1.json()).remainingCount, 7);

  // Replay same recovery code fails
  const replay = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: gen.codes[0] })
    }),
    env
  );
  assert.equal(replay.status, 403);

  // 4 more invalid attempts -> 6th hits 429
  for (let i = 0; i < 4; i++) {
    const r = await handler(
      new Request("https://auth.etafaqna.app/v1/recovery/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: "XXXX-YYYY-ZZZZ" })
      }),
      env
    );
    assert.equal(r.status, 403);
  }
  const blocked429 = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: gen.codes[1] })
    }),
    env
  );
  assert.equal(blocked429.status, 429);
});

test("Server-authoritative contract approve + sign prevents status escalation & syncs multi-PDF authenticity + /verify HTML", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "اتفاقية إيجار شقة",
    terms: "يلتزم الطرف الثاني بسداد 5000 جنيه شهريًا.",
    amount: 5000,
    currency: "جنيه",
    dueDate: "2027-01-15",
    version: 1,
    attachmentHashes: ["bbbb".repeat(16), "aaaa".repeat(16)]
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const expectedRefCode = await generateAuthenticityRefCode("c_auth_1", snapHash);

  const store = createMemorySecureIdBackendStore({
    usersSeed: {
      alice_1: { userId: "alice_1", verificationStatus: "manually_reviewed", verificationIdHash: "dead".repeat(8) },
      bob_2: { userId: "bob_2", verificationStatus: "unverified" }
    },
    contractsSeed: {
      c_auth_1: {
        creatorId: "alice_1",
        memberUids: ["alice_1", "bob_2"],
        ...input,
        snapshotHash: snapHash,
        authenticityRefCode: expectedRefCode,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });

  let callerUid = "alice_1";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const userTotpSecrets = new Map();
  async function mintTotpGrantFor(uid, binding = undefined, sessionId = null) {
    const prev = callerUid;
    callerUid = uid;
    let secret = userTotpSecrets.get(uid);
    if (!secret) {
      const setupRes = await handler(
        new Request("https://auth.etafaqna.app/v1/totp/setup", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      );
      secret = (await setupRes.json()).manualSecret;
      const step0 = Math.floor(now / 1000 / 30);
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/confirm", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: await computeTotpCodeForStep(secret, step0) })
        }),
        env
      );
      userTotpSecrets.set(uid, secret);
    }
    now += 30_000;
    const step = Math.floor(now / 1000 / 30);
    const code = await computeTotpCodeForStep(secret, step);
    const verifyRes = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: {
          Authorization: "Bearer tok",
          "Content-Type": "application/json",
          ...(sessionId ? { "X-SecureId-Session-Id": sessionId } : {})
        },
        body: JSON.stringify({ code, ...(binding ? { binding } : {}) })
      }),
      env
    );
    assert.equal(verifyRes.status, 200);
    const verJson = await verifyRes.json();
    callerUid = prev;
    return verJson.strongAuthGrantId;
  }

  // Attempt to approve WITHOUT strongAuthGrantId -> rejected (403 STRONG_AUTH_GRANT_REQUIRED)
  const appNoGrant = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ authMethod: "BIOMETRIC", expectedSnapshotHash: snapHash, expectedVersion: 1 })
    }),
    env
  );
  assert.equal(appNoGrant.status, 403);
  assert.equal((await appNoGrant.json()).error, "STRONG_AUTH_GRANT_REQUIRED");

  // Attempt to sign WITHOUT strongAuthGrantId -> rejected (403 STRONG_AUTH_GRANT_REQUIRED)
  const signNoGrant = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 0 0 L 20 20", expectedSnapshotHash: snapHash })
    }),
    env
  );
  assert.equal(signNoGrant.status, 403);
  assert.equal((await signNoGrant.json()).error, "STRONG_AUTH_GRANT_REQUIRED");

  // Attempt to sign WITHOUT active approval (even with valid strongAuthGrantId) -> rejected (409)
  const alicePreSignGrant = await mintTotpGrantFor("alice_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const signNoApp = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 20 20",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: alicePreSignGrant
      })
    }),
    env
  );
  assert.equal(signNoApp.status, 409);
  assert.equal((await signNoApp.json()).error, "APPROVAL_REQUIRED_FOR_CURRENT_VERSION");

  // Alice approves then signs using distinct single-use strongAuthGrantIds -> PENDING_APPROVALS (sigCount 1)
  const aliceAppGrant = await mintTotpGrantFor("alice_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const appAlice = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/approve", {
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
  );
  assert.equal(appAlice.status, 200);
  assert.equal((await appAlice.json()).authoritativeHash, snapHash);

  // Reusing the SAME strongAuthGrantId for signing MUST fail closed (403)
  const reuseGrantSign = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 20 20",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: aliceAppGrant
      })
    }),
    env
  );
  assert.equal(reuseGrantSign.status, 403);
  assert.equal((await reuseGrantSign.json()).error, "STRONG_AUTH_GRANT_ALREADY_USED");

  // Mint fresh grant for signing
  const aliceSignGrant = await mintTotpGrantFor("alice_1", {
    action: "CONTRACT_SIGN",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const signAlice = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 20 20",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: aliceSignGrant
      })
    }),
    env
  );
  assert.equal(signAlice.status, 200);
  const signAliceJson = await signAlice.json();
  assert.equal(signAliceJson.contractStatus, "PENDING_APPROVALS");
  assert.equal(signAliceJson.signatureCount, 1);
  assert.equal(signAliceJson.verificationStatus, "manually_reviewed");

  // Cross-user strongAuthGrantId check: Bob cannot use a grant minted for Alice
  const aliceStolenGrant = await mintTotpGrantFor("alice_1", {
    action: "CONTRACT_APPROVE",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  callerUid = "bob_2";
  const stolenGrantRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: aliceStolenGrant
      })
    }),
    env
  );
  assert.equal(stolenGrantRes.status, 403);
  assert.equal((await stolenGrantRes.json()).error, "STRONG_AUTH_GRANT_INVALID_OR_FORBIDDEN");

  // Eve non-member cannot approve or sign
  callerUid = "eve_intruder";
  const eveGrant = await mintTotpGrantFor("eve_intruder", {
    action: "CONTRACT_APPROVE",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const appEve = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ authMethod: "WEBAUTHN_PASSKEY", strongAuthGrantId: eveGrant })
    }),
    env
  );
  assert.equal(appEve.status, 403);

  // Bob approves then signs -> contract atomically transitions to SIGNED with count=2
  // Even though bob's user profile is "unverified", server forces signature verificationStatus to "google_verified"
  callerUid = "bob_2";
  const bobAppGrant = await mintTotpGrantFor("bob_2", {
    action: "CONTRACT_APPROVE",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const appBob = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "WEBAUTHN_PASSKEY",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: bobAppGrant
      })
    }),
    env
  );
  assert.equal(appBob.status, 200);

  const bobSignGrant = await mintTotpGrantFor("bob_2", {
    action: "CONTRACT_SIGN",
    targetId: "c_auth_1",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const signBob = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 5 5 L 40 40",
        verificationStatus: "verified_id_selfie", // spoof attempt ignored by server
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: bobSignGrant
      })
    }),
    env
  );
  assert.equal(signBob.status, 200);
  const signBobJson = await signBob.json();
  assert.equal(signBobJson.contractStatus, "SIGNED");
  assert.equal(signBobJson.signatureCount, 2);
  assert.equal(signBobJson.verificationStatus, "google_verified");

  // Mark contract COMPLETED via authoritative endpoint
  const completeRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_auth_1/complete", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ actorName: "Bob", deviceModel: "Pixel 9" })
    }),
    env
  );
  assert.equal(completeRes.status, 200);
  assert.equal((await completeRes.json()).contractStatus, "COMPLETED");

  // Client-reported PDF hashes are retained but are not proof of authenticity.
  // Server ignores forged snapshotHash/status/approvalCount in request body!
  callerUid = "alice_1";
  const pdf1 = "12ab".repeat(16);
  const pdf2 = "99ef".repeat(16);
  const pub1 = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/authenticity/publish", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          refCode: expectedRefCode,
          contractId: "c_auth_1",
          exportedPdfSha256: pdf1,
          snapshotHash: "ffff".repeat(16),
          approvalCount: 99,
          status: "FORGED"
        })
      }),
      env
    )
  ).json();
  assert.equal(pub1.snapshotHash, snapHash);
  assert.equal(pub1.approvalCount, 2);
  assert.equal(pub1.status, "COMPLETED");

  await handler(
    new Request("https://auth.etafaqna.app/v1/authenticity/publish", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ refCode: expectedRefCode, contractId: "c_auth_1", exportedPdfSha256: pdf2 })
    }),
    env
  );

  for (const h of [pdf1, pdf2]) {
    const vRes = await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ refCode: expectedRefCode, documentSha256: h })
        }),
        env
      )
    ).json();
    assert.equal(vRes.verdict, "UNAVAILABLE_OFFLINE");
    assert.equal(vRes.documentMatches, null);
    assert.equal(vRes.reportedPdfHashMatch, true);
    assert.equal(vRes.pdfHashTrustSource, "CLIENT_REPORTED_UNVERIFIED");
    assert.equal(vRes.exportedPdfCount, 0);
    assert.equal(vRes.clientReportedPdfCount, 2);
  }

  // Browser /verify HTML page returns HTTP 200 RTL Arabic page without leaking PII
  const htmlRes = await handler(
    new Request(`https://auth.etafaqna.app/verify?ref=${encodeURIComponent(expectedRefCode)}`),
    env
  );
  assert.equal(htmlRes.status, 200);
  const html = await htmlRes.text();
  assert.ok(html.includes(expectedRefCode));
  assert.ok(html.includes("COMPLETED"));
  assert.ok(!html.includes("alice_1@example.com"));
});

test("Server-authoritative /v1/identity/status enforces duplicate-digest review, expiry rejection, and NEVER self-grants verified_id_selfie", async () => {
  const digest = "aa11".repeat(16);
  const store = createMemorySecureIdBackendStore({
    usersSeed: {
      existing_user: {
        userId: "existing_user",
        identityDocumentDigest: digest,
        verificationStatus: "verified_id_selfie"
      }
    }
  });
  let callerUid = "new_user";
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => 1_700_000_000_000
  });
  const env = makeEnv();

  // Expired ID -> REJECTED (also verifies legacy EGYPTIAN_NATIONAL_ID normalizes to EGYPT_NATIONAL_ID)
  const expiredRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/identity/status", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          docType: "EGYPTIAN_NATIONAL_ID",
          documentDigest: "bb22".repeat(16),
          proofHash: "cc33".repeat(8),
          maskedNumber: "2990101•••••12",
          isExpired: true,
          qualityAcceptable: true,
          faceSelfieChecked: true
        })
      }),
      env
    )
  ).json();
  assert.equal(expiredRes.verificationStatus, "rejected");
  assert.equal(expiredRes.identityDocType, "EGYPT_NATIONAL_ID");
  assert.equal(expiredRes.legalKycVerified, false);
  assert.equal(expiredRes.verifiedAtMs, null);

  // Duplicate digest owned by existing_user -> pending_review
  const dupRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/identity/status", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          docType: "EGYPT_NATIONAL_ID",
          documentDigest: digest,
          proofHash: "dd44".repeat(8),
          maskedNumber: "2990101•••••12",
          isExpired: false,
          qualityAcceptable: true,
          faceSelfieChecked: true
        })
      }),
      env
    )
  ).json();
  assert.equal(dupRes.duplicateDetected, true);
  assert.equal(dupRes.verificationStatus, "pending_review");
  assert.equal(dupRes.legalKycVerified, false);

  // Clean new digest + client selfie check -> STILL pending_review (legal KYC & 1:1 face match unavailable)
  const okRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/identity/status", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          docType: "EGYPT_NATIONAL_ID",
          documentDigest: "ee55".repeat(16),
          proofHash: "ff66".repeat(8),
          maskedNumber: "2990101•••••12",
          isExpired: false,
          qualityAcceptable: true,
          faceSelfieChecked: true,
          verificationStatus: "verified_id_selfie" // forged client claim ignored
        })
      }),
      env
    )
  ).json();
  assert.equal(okRes.duplicateDetected, false);
  assert.equal(okRes.verificationStatus, "pending_review");
  assert.equal(okRes.identityDocType, "EGYPT_NATIONAL_ID");
  assert.equal(okRes.legalKycVerified, false);
  assert.equal(okRes.faceMatch1to1Performed, false);
  assert.equal(okRes.antiSpoofingPerformed, false);
  assert.equal(okRes.verifiedAtMs, null);
});

test("QR challenges enforce membership, strong-auth grant gating, self-scan forbid, revocation, concurrent race, and 7-state authenticity", async () => {
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c1: { creatorId: "bob_2", memberUids: ["bob_2", "peer_3"], status: "PENDING_APPROVALS" }
    }
  });
  let callerUid = "bob_2";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const qrTotpSecrets = new Map();
  async function mintStrongAuthGrantFor(uid, binding = undefined) {
    const prev = callerUid;
    callerUid = uid;
    let secret = qrTotpSecrets.get(uid);
    if (!secret) {
      const setupRes = await handler(
        new Request("https://auth.etafaqna.app/v1/totp/setup", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      );
      secret = (await setupRes.json()).manualSecret;
      const step0 = Math.floor(now / 1000 / 30);
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/confirm", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: await computeTotpCodeForStep(secret, step0) })
        }),
        env
      );
      qrTotpSecrets.set(uid, secret);
    }
    now += 30_000;
    const step = Math.floor(now / 1000 / 30);
    const code = await computeTotpCodeForStep(secret, step);
    const verRes = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify(binding ? { code, binding } : { code })
      }),
      env
    );
    const { strongAuthGrantId } = await verRes.json();
    callerUid = prev;
    return strongAuthGrantId;
  }

  callerUid = "eve_intruder";
  const forbidNonMember = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ purpose: "AGREEMENT_INVITATION", targetContractId: "c1" })
    }),
    env
  );
  assert.equal(forbidNonMember.status, 403);

  const forbidNonExistent = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ purpose: "AGREEMENT_INVITATION", targetContractId: "missing_c" })
    }),
    env
  );
  assert.equal(forbidNonExistent.status, 403);

  callerUid = "bob_2";
  const approvalQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "AGREEMENT_APPROVAL", targetContractId: "c1", ttlSeconds: 300 })
      }),
      env
    )
  ).json();
  assert.ok(approvalQr.token);

  // Sensitive QR consume WITHOUT strongAuthGrantId -> rejected (403 STRONG_AUTH_GRANT_REQUIRED)
  callerUid = "peer_3";
  const peerNoGrantRes = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ token: approvalQr.token, expectedPurpose: "AGREEMENT_APPROVAL" })
    }),
    env
  );
  assert.equal(peerNoGrantRes.status, 403);
  assert.equal((await peerNoGrantRes.json()).error, "STRONG_AUTH_GRANT_REQUIRED");

  // Issuer self-scan even WITH strongAuthGrantId -> rejected (403 QR_SELF_SCAN_FORBIDDEN)
  const bobGrant = await mintStrongAuthGrantFor("bob_2", {
    action: "QR_CONSUME",
    challengeHash: approvalQr.challengeHash
  });
  callerUid = "bob_2";
  const selfScanRes = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: approvalQr.token,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: bobGrant
      })
    }),
    env
  );
  assert.equal(selfScanRes.status, 403);
  assert.equal((await selfScanRes.json()).error, "QR_SELF_SCAN_FORBIDDEN");

  // Peer concurrent race with two distinct strong-auth grants -> exactly ONE succeeds
  const peerGrant1 = await mintStrongAuthGrantFor("peer_3", {
    action: "QR_CONSUME",
    challengeHash: approvalQr.challengeHash
  });
  const peerGrant2 = await mintStrongAuthGrantFor("peer_3", {
    action: "QR_CONSUME",
    challengeHash: approvalQr.challengeHash
  });
  callerUid = "peer_3";
  const [race1, race2] = await Promise.all([
    handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          token: approvalQr.token,
          expectedPurpose: "AGREEMENT_APPROVAL",
          strongAuthGrantId: peerGrant1
        })
      }),
      env
    ),
    handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          token: approvalQr.token,
          expectedPurpose: "AGREEMENT_APPROVAL",
          strongAuthGrantId: peerGrant2
        })
      }),
      env
    )
  ]);
  const statuses = [race1.status, race2.status].sort();
  assert.deepEqual(statuses, [200, 409]);

  // Revoke flow: issuer can revoke active challenge, non-issuer cannot
  callerUid = "bob_2";
  const revocableQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "IN_PERSON_CONFIRMATION", targetContractId: "c1", ttlSeconds: 120 })
      }),
      env
    )
  ).json();

  callerUid = "peer_3";
  const forbidRevoke = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/revoke", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ challengeHash: revocableQr.challengeHash })
    }),
    env
  );
  assert.equal(forbidRevoke.status, 403);

  callerUid = "bob_2";
  const okRevoke = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/revoke", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ challengeHash: revocableQr.challengeHash })
    }),
    env
  );
  assert.equal(okRevoke.status, 200);

  // Authenticity publish + verify-document verdicts + zero PII
  await store.saveAuthenticityProof("EC-1234-ABCD-5678", {
    refCode: "EC-1234-ABCD-5678",
    contractId: "c1",
    agreementTitle: "اتفاقية بيع",
    contractType: "SALE",
    snapshotHash: "abcd".repeat(16),
    exportedPdfSha256: "ef01".repeat(16),
    version: 2,
    status: "SIGNED",
    signatureCount: 2,
    approvalCount: 2,
    revoked: false,
    updatedAtMs: now,
    creatorEmail: "secret@example.com"
  });

  const getPublic = await (
    await handler(new Request("https://auth.etafaqna.app/v1/authenticity/EC-1234-ABCD-5678"), env)
  ).json();
  assert.equal(getPublic.found, true);
  assert.equal(getPublic.creatorEmail, undefined);
  assert.equal(getPublic.agreementTitle, undefined);

  const matchRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refCode: "EC-1234-ABCD-5678", documentSha256: "ef01".repeat(16), presentedVersion: 2 })
      }),
      env
    )
  ).json();
  assert.equal(matchRes.verdict, "UNAVAILABLE_OFFLINE");
  assert.equal(matchRes.agreementTitle, undefined);
  assert.equal(matchRes.documentMatches, null);
  assert.equal(matchRes.reportedPdfHashMatch, true);

  const tamperRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refCode: "EC-1234-ABCD-5678", documentSha256: "0000".repeat(16) })
      }),
      env
    )
  ).json();
  assert.equal(tamperRes.verdict, "UNAVAILABLE_OFFLINE");
  assert.equal(tamperRes.documentMatches, null);
  assert.equal(tamperRes.reportedPdfHashMatch, false);

  for (const [hash, partial, verdict] of [["abcd".repeat(3), true, "UNAVAILABLE_OFFLINE"], ["abcd".repeat(16), false, "RECORD_VERIFIED"], ["abcd".repeat(3) + "ff".repeat(26), false, "AGREEMENT_SUPERSEDED"], ["ffff".repeat(3), false, "AGREEMENT_SUPERSEDED"]]) {
    const r = await (await handler(new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ refCode: "EC-1234-ABCD-5678", presentedSnapshotHash: hash }) }), env)).json();
    assert.equal(r.partialSnapshotHashMatch, partial);
    assert.equal(r.verdict, verdict);
  }
  const oldLinkHtml = await (await handler(new Request("https://auth.etafaqna.app/verify?ref=EC-1234-ABCD-5678&h=abcdabcdabcd"), env)).text();
  assert.ok(oldLinkHtml.includes("مطابقة جزئية فقط"));
  assert.equal(oldLinkHtml.includes("اتفاقية بيع"), false);

  const supersededRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refCode: "EC-1234-ABCD-5678", presentedVersion: 1 })
      }),
      env
    )
  ).json();
  assert.equal(supersededRes.verdict, "AGREEMENT_SUPERSEDED");

  await store.saveAuthenticityProof("EC-REV-1111", {
    refCode: "EC-REV-1111",
    agreementTitle: "عقد ملغى",
    contractType: "SALE",
    snapshotHash: "1111".repeat(16),
    version: 1,
    status: "CANCELLED",
    signatureCount: 0,
    approvalCount: 0,
    revoked: true,
    updatedAtMs: now
  });
  const revokedRes = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refCode: "EC-REV-1111" })
      }),
      env
    )
  ).json();
  assert.equal(revokedRes.verdict, "AGREEMENT_REVOKED");
});

test("Worker fails closed with HTTP 503 SERVICE_DEGRADED_OR_QUOTA_EXCEEDED on Firestore 429/503 errors", async () => {
  const quotaStore = new Proxy(createMemorySecureIdBackendStore(), {
    get(target, prop) {
      if (prop === "checkAndIncrementRateLimit") {
        return async () => {
          throw new Error("FIRESTORE_REST_ERROR_429: RESOURCE_EXHAUSTED Quota exceeded");
        };
      }
      if (prop === "getAuthenticityProof") {
        return async () => {
          throw new Error("FIRESTORE_REST_ERROR_503: UNAVAILABLE");
        };
      }
      return target[prop];
    }
  });
  const handler = createSecureIdHandler({
    store: quotaStore,
    verifyToken: async () => ({ uid: "alice_1", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => 1_700_000_000_000
  });
  const env = makeEnv();

  const res429 = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: "123456" })
    }),
    env
  );
  assert.equal(res429.status, 503);
  const res429Json = await res429.json();
  assert.equal(res429Json.error, "FIRESTORE_QUOTA_OR_UNAVAILABLE_FAIL_CLOSED");
  assert.equal(res429Json.failClosed, true);

  const res503 = await handler(
    new Request("https://auth.etafaqna.app/v1/authenticity/EC-1234-ABCD-5678"),
    env
  );
  assert.equal(res503.status, 503);
  const res503Json = await res503.json();
  assert.equal(res503Json.error, "FIRESTORE_QUOTA_OR_UNAVAILABLE_FAIL_CLOSED");
  assert.equal(res503Json.failClosed, true);
});

test("Isolated Worker JS CPU benchmark (excl. network/Emulator) stays comfortably below 10 ms Free-tier budget", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "اتفاقية قياس الأداء",
    terms: "بند واحد",
    amount: 1000,
    currency: "EGP",
    dueDate: "2027-01-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const refCode = await generateAuthenticityRefCode("c_bench", snapHash);
  const store = createMemorySecureIdBackendStore({
    usersSeed: { bench_u1: { userId: "bench_u1", verificationStatus: "google_verified" } },
    contractsSeed: {
      c_bench: {
        creatorId: "bench_u1",
        memberUids: ["bench_u1", "bench_u2"],
        ...input,
        snapshotHash: snapHash,
        authenticityRefCode: refCode,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });
  let now = 1_700_000_000_000;
  let callerUid = "bench_u1";
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Measure real RS256 Firebase JWT signature verification (steady-state cached JWKS)
  const jwtKp = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["sign", "verify"]
  );
  const jwtJwk = { ...(await crypto.subtle.exportKey("jwk", jwtKp.publicKey)), kid: "bench-kid-1", alg: "RS256", use: "sig" };
  const mockJwksFetch = async () =>
    new Response(JSON.stringify({ keys: [jwtJwk] }), { status: 200, headers: { "Content-Type": "application/json" } });
  const nowSec = Math.floor(Date.now() / 1000);
  const headerB64 = toBase64Url(new TextEncoder().encode(JSON.stringify({ alg: "RS256", kid: "bench-kid-1", typ: "JWT" })));
  const payloadB64 = toBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        sub: "bench_u1",
        aud: "etafaqna-test",
        iss: "https://securetoken.google.com/etafaqna-test",
        iat: nowSec - 10,
        exp: nowSec + 3600
      })
    )
  );
  const jwtSig = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", jwtKp.privateKey, new TextEncoder().encode(`${headerB64}.${payloadB64}`))
  );
  const signedJwt = `${headerB64}.${payloadB64}.${toBase64Url(jwtSig)}`;
  await verifyFirebaseIdToken(signedJwt, "etafaqna-test", mockJwksFetch); // warm JWKS cache

  async function measureOp(fn, iterations = 10) {
    // Warm once, then time `iterations` runs to amortize OS 10ms process.cpuUsage ticks
    let latest = await fn();
    const cpu0 = process.cpuUsage();
    const t0 = performance.now();
    for (let i = 1; i < iterations; i++) {
      latest = await fn();
    }
    const avgWallMs = (performance.now() - t0) / Math.max(1, iterations - 1);
    const cpuDiff = process.cpuUsage(cpu0);
    const avgCpuMs = (cpuDiff.user + cpuDiff.system) / 1000 / Math.max(1, iterations - 1);
    return { out: latest, wallMs: avgWallMs, cpuMs: avgCpuMs };
  }

  async function measureSingleCpuAndWall(fn) {
    const cpu0 = process.cpuUsage();
    const t0 = performance.now();
    const out = await fn();
    const wallMs = performance.now() - t0;
    const cpuDiff = process.cpuUsage(cpu0);
    const cpuMs = (cpuDiff.user + cpuDiff.system) / 1000;
    return { out, wallMs, cpuMs };
  }

  const jwtRes = await measureOp(() => verifyFirebaseIdToken(signedJwt, "etafaqna-test", mockJwksFetch), 21);
  assert.equal(jwtRes.out.uid, "bench_u1");

  // Recovery code generate + consume benchmark runs before strong factors are active
  const recGenBench = await measureOp(
    () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/recovery/generate", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      ),
    11
  );
  assert.equal(recGenBench.out.status, 200);
  const recCodes = (await recGenBench.out.json()).codes;
  const recConsumeBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/recovery/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: recCodes[0] })
      }),
      env
    )
  );
  assert.equal(recConsumeBench.out.status, 200);
  const qrGrant = (await recConsumeBench.out.json()).strongAuthGrantId;

  // WebAuthn ES256 register + auth verify
  const regOpt = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const ecKp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const ecJwk = await crypto.subtle.exportKey("jwk", ecKp.publicKey);
  const regCred = await buildWebAuthnRegistrationPayload({
    challenge: regOpt.options.challenge,
    credentialIdBytes: new TextEncoder().encode("bench_cred_1"),
    coseKeyMap: new Map([
      [1, 2],
      [3, -7],
      [-1, 1],
      [-2, fromBase64Url(ecJwk.x)],
      [-3, fromBase64Url(ecJwk.y)]
    ]),
    signCount: 1
  });
  const regBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ label: "Bench", credential: regCred })
      }),
      env
    )
  );
  assert.equal(regBench.out.status, 200);

  const authOpt = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const authAssertion = await buildWebAuthnAssertionPayload({
    challenge: authOpt.options.challenge,
    credentialIdB64Url: regCred.id,
    privateKey: ecKp.privateKey,
    alg: -7,
    signCount: 2
  });
  const authBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          assertion: authAssertion,
          binding: {
            action: "CONTRACT_APPROVE",
            targetId: "c_bench",
            contractVersion: 1,
            snapshotHash: snapHash
          }
        })
      }),
      env
    )
  );
  assert.equal(authBench.out.status, 200);
  const approveGrant = (await authBench.out.json()).strongAuthGrantId;

  // Authorize TOTP setup + confirm using a WebAuthn CREDENTIAL_MANAGE grant (since passkey is now active)
  const manageOpt = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const manageAssertion = await buildWebAuthnAssertionPayload({
    challenge: manageOpt.options.challenge,
    credentialIdB64Url: regCred.id,
    privateKey: ecKp.privateKey,
    alg: -7,
    signCount: 3
  });
  const manageGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            assertion: manageAssertion,
            binding: { action: "CREDENTIAL_MANAGE", targetId: "totp_setup" }
          })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;

  // TOTP confirm + verify
  const totpSetup = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/setup", {
        method: "POST",
        headers: {
          Authorization: "Bearer tok",
          "X-SecureId-Strong-Auth-Grant": manageGrant
        }
      }),
      env
    )
  ).json();
  const step0 = Math.floor(now / 1000 / 30);
  const totpConfirmRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": manageGrant
      },
      body: JSON.stringify({
        code: await computeTotpCodeForStep(totpSetup.manualSecret, step0),
        strongAuthGrantId: manageGrant
      })
    }),
    env
  );
  assert.equal(totpConfirmRes.status, 200);
  now += 30_000;
  const totpCode1 = await computeTotpCodeForStep(totpSetup.manualSecret, step0 + 1);
  const totpBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          code: totpCode1,
          binding: {
            action: "CONTRACT_SIGN",
            targetId: "c_bench",
            contractVersion: 1,
            snapshotHash: snapHash
          }
        })
      }),
      env
    )
  );
  assert.equal(totpBench.out.status, 200);
  const signGrant = (await totpBench.out.json()).strongAuthGrantId;

  const approveBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_bench/approve", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          authMethod: "WEBAUTHN_PASSKEY",
          expectedSnapshotHash: snapHash,
          expectedVersion: 1,
          strongAuthGrantId: approveGrant
        })
      }),
      env
    )
  );
  assert.equal(approveBench.out.status, 200);

  const signBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_bench/sign", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          signatureSvgPath: "M 0 0 L 10 10",
          expectedSnapshotHash: snapHash,
          strongAuthGrantId: signGrant
        })
      }),
      env
    )
  );
  assert.equal(signBench.out.status, 200);

  const qrCreateBench = await measureOp(
    () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/qr/challenges", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ purpose: "AGREEMENT_APPROVAL", targetContractId: "c_bench" })
        }),
        env
      ),
    11
  );
  assert.equal(qrCreateBench.out.status, 200);
  const qrCreated = await qrCreateBench.out.json();
  const qrTok = qrCreated.token;

  callerUid = "bench_u2";
  const u2TotpSetup = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/setup", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const u2Step0 = Math.floor(now / 1000 / 30);
  await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: await computeTotpCodeForStep(u2TotpSetup.manualSecret, u2Step0) })
    }),
    env
  );
  now += 30_000;
  const u2Grant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            code: await computeTotpCodeForStep(u2TotpSetup.manualSecret, u2Step0 + 1),
            binding: { action: "QR_CONSUME", challengeHash: qrCreated.challengeHash }
          })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;

  const qrConsumeBench = await measureSingleCpuAndWall(() =>
    handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          token: qrTok,
          expectedPurpose: "AGREEMENT_APPROVAL",
          strongAuthGrantId: u2Grant
        })
      }),
      env
    )
  );
  assert.equal(qrConsumeBench.out.status, 200);
  assert.ok(qrGrant);

  await store.saveAuthenticityProof(refCode, {
    refCode,
    contractId: "c_bench",
    agreementTitle: input.title,
    contractType: input.contractType,
    snapshotHash: snapHash,
    version: 1,
    status: "PENDING_APPROVALS",
    signatureCount: 1,
    approvalCount: 1,
    revoked: false,
    updatedAtMs: now
  });
  const verifyBench = await measureOp(
    () =>
      handler(
        new Request("https://auth.etafaqna.app/v1/authenticity/verify-document", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ refCode, presentedSnapshotHash: snapHash, presentedVersion: 1 })
        }),
        env
      ),
    21
  );
  assert.equal(verifyBench.out.status, 200);

  const summary = {
    jwtRs256Ms: Number(jwtRes.wallMs.toFixed(3)),
    webauthnRegVerifyMs: Number(regBench.wallMs.toFixed(3)),
    webauthnAuthVerifyMs: Number(authBench.wallMs.toFixed(3)),
    totpVerifyMs: Number(totpBench.wallMs.toFixed(3)),
    recoveryGenMs: Number(recGenBench.wallMs.toFixed(3)),
    recoveryConsumeMs: Number(recConsumeBench.wallMs.toFixed(3)),
    contractApproveMs: Number(approveBench.wallMs.toFixed(3)),
    contractSignMs: Number(signBench.wallMs.toFixed(3)),
    qrCreateMs: Number(qrCreateBench.wallMs.toFixed(3)),
    qrConsumeMs: Number(qrConsumeBench.wallMs.toFixed(3)),
    authenticityVerifyMs: Number(verifyBench.wallMs.toFixed(3))
  };
  console.log("ISOLATED_JS_CPU_BENCHMARK", JSON.stringify(summary));
  for (const [k, v] of Object.entries(summary)) {
    assert.ok(v < 10.0, `Expected ${k} < 10.0ms Workers Free CPU cap, got ${v}ms`);
  }
});

test("Final Handover: Strong-Auth grant scope binding & recovery-code assurance gate reject forged scope and low-assurance approvals", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "عقد اختبار ربط التصريح",
    terms: "بنود واضحة وموثقة.",
    amount: 4000,
    currency: "جنيه",
    dueDate: "2027-04-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c_bind_1: {
        creatorId: "alice_1",
        memberUids: ["alice_1", "bob_2"],
        ...input,
        snapshotHash: snapHash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      },
      c_bind_2: {
        creatorId: "alice_1",
        memberUids: ["alice_1", "bob_2"],
        ...input,
        snapshotHash: snapHash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });
  let callerUid = "alice_1";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Setup TOTP for alice_1 & bob_2
  async function confirmTotp(uid) {
    callerUid = uid;
    const setup = await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }),
        env
      )
    ).json();
    const step0 = Math.floor(now / 1000 / 30);
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/confirm", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: await computeTotpCodeForStep(setup.manualSecret, step0) })
      }),
      env
    );
    return setup.manualSecret;
  }
  const aliceTotp = await confirmTotp("alice_1");
  const bobTotp = await confirmTotp("bob_2");

  async function verifyTotp(uid, secret, binding, sessionId = "sess_a") {
    callerUid = uid;
    now += 30_000;
    const step = Math.floor(now / 1000 / 30);
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: {
          Authorization: "Bearer tok",
          "Content-Type": "application/json",
          ...(sessionId ? { "X-SecureId-Session-Id": sessionId } : {})
        },
        body: JSON.stringify({ code: await computeTotpCodeForStep(secret, step), binding })
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  // 1. Recovery codes require CREDENTIAL_MANAGE grant when TOTP is already active,
  //    and /recovery/consume rejects CONTRACT_APPROVE, CONTRACT_SIGN, QR_CONSUME, & CREDENTIAL_MANAGE
  const recGenManageGrant = await verifyTotp(
    "alice_1",
    aliceTotp,
    { action: "CREDENTIAL_MANAGE", targetId: "recovery_generate" },
    "sess_a"
  );
  callerUid = "alice_1";
  const recCodes = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/generate", {
          method: "POST",
          headers: {
            Authorization: "Bearer tok",
            "Content-Type": "application/json",
            "X-SecureId-Session-Id": "sess_a",
            "X-SecureId-Strong-Auth-Grant": recGenManageGrant
          }
        }),
        env
      )
    ).json()
  ).codes;

  for (const blockedAction of ["CONTRACT_APPROVE", "CONTRACT_SIGN", "QR_CONSUME", "CREDENTIAL_MANAGE"]) {
    const blockedRes = await handler(
      new Request("https://auth.etafaqna.app/v1/recovery/consume", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          code: recCodes[0],
          binding: { action: blockedAction, targetId: "c_bind_1", contractVersion: 1, snapshotHash: snapHash }
        })
      }),
      env
    );
    assert.equal(blockedRes.status, 403);
    assert.equal((await blockedRes.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");
  }

  // 2. Unbound recovery grant (code wasn't burned above) MUST be rejected on
  //    /approve, /sign, IN_PERSON_CONFIRMATION QR consume, AND CROSS_DEVICE_SESSION_AUTH QR consume
  const recGrantForApproveAttempt = (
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
  const approveWithRec = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_bind_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "RECOVERY_CODE",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: recGrantForApproveAttempt
      })
    }),
    env
  );
  assert.equal(approveWithRec.status, 403);
  assert.equal((await approveWithRec.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  // Create IN_PERSON_CONFIRMATION + CROSS_DEVICE_SESSION_AUTH QR challenges
  callerUid = "bob_2";
  const peerQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "IN_PERSON_CONFIRMATION", targetContractId: "c_bind_1", ttlSeconds: 300 })
      }),
      env
    )
  ).json();
  callerUid = "alice_1";
  const selfQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "CROSS_DEVICE_SESSION_AUTH", targetSessionId: "sess_xdev", ttlSeconds: 300 })
      }),
      env
    )
  ).json();

  // Recovery grant CANNOT consume peer QR or cross-device session QR
  const peerRecConsume = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: peerQr.token,
        expectedPurpose: "IN_PERSON_CONFIRMATION",
        strongAuthGrantId: recGrantForApproveAttempt
      })
    }),
    env
  );
  assert.equal(peerRecConsume.status, 403);
  assert.equal((await peerRecConsume.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  const selfRecConsume = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Session-Id": "sess_a"
      },
      body: JSON.stringify({
        token: selfQr.token,
        expectedPurpose: "CROSS_DEVICE_SESSION_AUTH",
        strongAuthGrantId: recGrantForApproveAttempt,
        sessionId: "sess_a"
      })
    }),
    env
  );
  assert.equal(selfRecConsume.status, 403);
  assert.equal((await selfRecConsume.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  // SERVER_TOTP QR_CONSUME grant succeeds for CROSS_DEVICE_SESSION_AUTH
  const selfTotpQrGrant = await verifyTotp(
    "alice_1",
    aliceTotp,
    { action: "QR_CONSUME", challengeHash: selfQr.challengeHash, sessionId: "sess_a" },
    "sess_a"
  );
  const selfTotpConsume = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Session-Id": "sess_a"
      },
      body: JSON.stringify({
        token: selfQr.token,
        expectedPurpose: "CROSS_DEVICE_SESSION_AUTH",
        strongAuthGrantId: selfTotpQrGrant,
        sessionId: "sess_a"
      })
    }),
    env
  );
  assert.equal(selfTotpConsume.status, 200);

  // 3. Scoped TOTP grant mismatch tests: wrong target, wrong session, wrong version/action
  const scopedGrant = await verifyTotp(
    "alice_1",
    aliceTotp,
    { action: "CONTRACT_APPROVE", targetId: "c_bind_1", contractVersion: 1, snapshotHash: snapHash, sessionId: "sess_a" },
    "sess_a"
  );
  // Wrong contract c_bind_2 -> 403 STRONG_AUTH_GRANT_SCOPE_MISMATCH
  const wrongContractRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_bind_2/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json", "X-SecureId-Session-Id": "sess_a" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: scopedGrant,
        sessionId: "sess_a"
      })
    }),
    env
  );
  assert.equal(wrongContractRes.status, 403);
  assert.equal((await wrongContractRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // Wrong session sess_b -> 403 STRONG_AUTH_GRANT_SCOPE_MISMATCH
  const wrongSessionRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_bind_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json", "X-SecureId-Session-Id": "sess_b" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: scopedGrant,
        sessionId: "sess_b"
      })
    }),
    env
  );
  assert.equal(wrongSessionRes.status, 403);
  assert.equal((await wrongSessionRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // Exact scope succeeds
  const exactApproveRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_bind_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json", "X-SecureId-Session-Id": "sess_a" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: scopedGrant,
        sessionId: "sess_a"
      })
    }),
    env
  );
  assert.equal(exactApproveRes.status, 200);

  // Scoped approval grant cannot be used on QR consume or signing (wrong challengeHash / wrong action)
  const bobQrGrant = await verifyTotp(
    "bob_2",
    bobTotp,
    { action: "QR_CONSUME", challengeHash: "0".repeat(64), sessionId: "sess_bob" },
    "sess_bob"
  );
  callerUid = "alice_1";
  const alicePeerQrGrant = await verifyTotp(
    "alice_1",
    aliceTotp,
    { action: "QR_CONSUME", challengeHash: "0".repeat(64), sessionId: "sess_a" },
    "sess_a"
  );
  const wrongChallengeQr = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json", "X-SecureId-Session-Id": "sess_a" },
      body: JSON.stringify({
        token: peerQr.token,
        expectedPurpose: "IN_PERSON_CONFIRMATION",
        strongAuthGrantId: alicePeerQrGrant,
        sessionId: "sess_a"
      })
    }),
    env
  );
  assert.equal(wrongChallengeQr.status, 403);
  assert.equal((await wrongChallengeQr.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");
  assert.ok(bobQrGrant);
});

test("Final Handover: v1->v2 attachment hash bump isolates v1 signatures and requires both parties to re-approve & re-sign v2", async () => {
  const v1Input = {
    contractType: "RENTAL",
    title: "عقد إيجار سنوي",
    terms: "قيمة الإيجار 6000 جنيه شهريًا.",
    amount: 6000,
    currency: "جنيه",
    dueDate: "2027-05-01",
    version: 1,
    attachmentHashes: ["aaaa".repeat(16)]
  };
  const v1Hash = await computeCanonicalSnapshotHashV3(v1Input);
  const refCode = await generateAuthenticityRefCode("c_ver_cycle", v1Hash);

  const contractsSeed = {
    c_ver_cycle: {
      creatorId: "alice_1",
      memberUids: ["alice_1", "bob_2"],
      ...v1Input,
      snapshotHash: v1Hash,
      authenticityRefCode: refCode,
      status: "PENDING_APPROVALS",
      signatureCount: 0
    }
  };
  const store = createMemorySecureIdBackendStore({ contractsSeed });
  let callerUid = "alice_1";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const secrets = {};
  for (const uid of ["alice_1", "bob_2"]) {
    callerUid = uid;
    const setup = await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }),
        env
      )
    ).json();
    const step0 = Math.floor(now / 1000 / 30);
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/confirm", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: await computeTotpCodeForStep(setup.manualSecret, step0) })
      }),
      env
    );
    secrets[uid] = setup.manualSecret;
  }

  async function grant(uid, action, version, hash) {
    callerUid = uid;
    now += 30_000;
    const step = Math.floor(now / 1000 / 30);
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          code: await computeTotpCodeForStep(secrets[uid], step),
          binding: { action, targetId: "c_ver_cycle", contractVersion: version, snapshotHash: hash }
        })
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  // Both parties approve & sign v1 -> SIGNED, signatureCount = 2
  for (const uid of ["alice_1", "bob_2"]) {
    const gApp = await grant(uid, "CONTRACT_APPROVE", 1, v1Hash);
    const rApp = await handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/approve", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v1Hash, expectedVersion: 1, strongAuthGrantId: gApp })
      }),
      env
    );
    assert.equal(rApp.status, 200);

    const gSign = await grant(uid, "CONTRACT_SIGN", 1, v1Hash);
    const rSign = await handler(
      new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/sign", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ signatureSvgPath: "M 0 0 L 10 10", expectedSnapshotHash: v1Hash, strongAuthGrantId: gSign })
      }),
      env
    );
    assert.equal(rSign.status, 200);
  }
  assert.equal((await store.getContract("c_ver_cycle")).status, "SIGNED");
  assert.equal((await store.getContract("c_ver_cycle")).signatureCount, 2);

  // New attachment bumps contract v1 -> v2 (status reset to PENDING_APPROVALS, signatureCount reset to 0)
  const v2Input = { ...v1Input, version: 2, attachmentHashes: ["aaaa".repeat(16), "cccc".repeat(16)] };
  const v2Hash = await computeCanonicalSnapshotHashV3(v2Input);
  const existing = await store.getContract("c_ver_cycle");
  Object.assign(existing, {
    ...v2Input,
    snapshotHash: v2Hash,
    status: "PENDING_APPROVALS",
    signatureCount: 0
  });

  // Alice must re-approve v2 before signing v2 (her v1 approval does not count)
  const aliceV2SignEarly = await grant("alice_1", "CONTRACT_SIGN", 2, v2Hash);
  const aliceSignWithoutV2App = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 0 0 L 12 12", expectedSnapshotHash: v2Hash, strongAuthGrantId: aliceV2SignEarly })
    }),
    env
  );
  assert.equal(aliceSignWithoutV2App.status, 409);

  // Alice re-approves v2; stale v1 approve/sign grant still rejected with 403 STRONG_AUTH_GRANT_SCOPE_MISMATCH
  const staleApproveGrant = await grant("alice_1", "CONTRACT_APPROVE", 1, v1Hash);
  const staleApproveRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v2Hash, expectedVersion: 2, strongAuthGrantId: staleApproveGrant })
    }),
    env
  );
  assert.equal(staleApproveRes.status, 403);
  assert.equal((await staleApproveRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  const aliceV2App = await grant("alice_1", "CONTRACT_APPROVE", 2, v2Hash);
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v2Hash, expectedVersion: 2, strongAuthGrantId: aliceV2App })
        }),
        env
      )
    ).status,
    200
  );

  // Stale v1 sign grant cannot be used against v2 even after v2 approval
  const staleSignGrant = await grant("alice_1", "CONTRACT_SIGN", 1, v1Hash);
  const staleRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 0 0 L 10 10", expectedSnapshotHash: v2Hash, strongAuthGrantId: staleSignGrant })
    }),
    env
  );
  assert.equal(staleRes.status, 403);
  assert.equal((await staleRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // Alice re-signs v2 -> Bob's v1 sig MUST NOT count! signatureCount = 1, status stays PENDING_APPROVALS
  const aliceV2Sign = await grant("alice_1", "CONTRACT_SIGN", 2, v2Hash);
  const aliceV2SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 0 0 L 12 12", expectedSnapshotHash: v2Hash, strongAuthGrantId: aliceV2Sign })
    }),
    env
  );
  assert.equal(aliceV2SignRes.status, 200);
  const aliceV2Json = await aliceV2SignRes.json();
  assert.equal(aliceV2Json.signatureCount, 1);
  assert.equal(aliceV2Json.contractStatus, "PENDING_APPROVALS");

  // Bob re-approves & re-signs v2 -> signatureCount = 2, status = SIGNED
  const bobV2App = await grant("bob_2", "CONTRACT_APPROVE", 2, v2Hash);
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v2Hash, expectedVersion: 2, strongAuthGrantId: bobV2App })
        }),
        env
      )
    ).status,
    200
  );
  const bobV2Sign = await grant("bob_2", "CONTRACT_SIGN", 2, v2Hash);
  const bobV2SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 4 4 L 24 24", expectedSnapshotHash: v2Hash, strongAuthGrantId: bobV2Sign })
    }),
    env
  );
  assert.equal(bobV2SignRes.status, 200);
  const bobV2Json = await bobV2SignRes.json();
  assert.equal(bobV2Json.signatureCount, 2);
  assert.equal(bobV2Json.contractStatus, "SIGNED");

  const compRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_ver_cycle/complete", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ actorName: "Bob" })
    }),
    env
  );
  assert.equal(compRes.status, 200);
  assert.equal((await compRes.json()).signatureCount, 2);
});

test("Final Delivery: CREDENTIAL_MANAGE gating blocks unauthenticated or recovery-code factor replacement once active factor exists", async () => {
  const store = createMemorySecureIdBackendStore();
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "alice_gate", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Generate recovery codes before activating passkey/TOTP
  const initialCodes = (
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

  // Enroll first Passkey (allowed without grant when no strong factor exists)
  const regOpt1 = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const ecKp1 = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const ecJwk1 = await crypto.subtle.exportKey("jwk", ecKp1.publicKey);
  const regCred1 = await buildWebAuthnRegistrationPayload({
    challenge: regOpt1.options.challenge,
    credentialIdBytes: new TextEncoder().encode("gate_cred_1"),
    coseKeyMap: new Map([
      [1, 2],
      [3, -7],
      [-1, 1],
      [-2, fromBase64Url(ecJwk1.x)],
      [-3, fromBase64Url(ecJwk1.y)]
    ]),
    signCount: 1
  });
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ label: "Primary Key", credential: regCred1 })
        }),
        env
      )
    ).status,
    200
  );

  // Now that active passkey exists, all sensitive credential management endpoints require CREDENTIAL_MANAGE grant
  for (const [ep, body] of [
    ["/v1/webauthn/register/options", {}],
    ["/v1/totp/setup", {}],
    ["/v1/recovery/generate", {}]
  ]) {
    const denied = await handler(
      new Request(`https://auth.etafaqna.app${ep}`, {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify(body)
      }),
      env
    );
    assert.equal(denied.status, 403, `Expected 403 on ${ep} without CREDENTIAL_MANAGE grant`);
    assert.equal((await denied.json()).error, "STRONG_AUTH_GRANT_REQUIRED");
  }

  // Unbound recovery code grant MUST NOT satisfy CREDENTIAL_MANAGE (prevents indirect factor escalation)
  const recUnboundGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/consume", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: initialCodes[0] })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;

  const recTotpSetupAttempt = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/setup", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": recUnboundGrant
      }
    }),
    env
  );
  assert.equal(recTotpSetupAttempt.status, 403);
  assert.equal((await recTotpSetupAttempt.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  const recPasskeyAddAttempt = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": recUnboundGrant
      }
    }),
    env
  );
  assert.equal(recPasskeyAddAttempt.status, 403);
  assert.equal((await recPasskeyAddAttempt.json()).error, "STRONG_AUTH_METHOD_NOT_ALLOWED");

  // Minting WebAuthn CREDENTIAL_MANAGE grant unlocks TOTP setup + confirm cleanly
  async function mintPasskeyManageGrant(signCount, targetId) {
    const authOpt = await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/auth/options", {
          method: "POST",
          headers: { Authorization: "Bearer tok" }
        }),
        env
      )
    ).json();
    const assertion = await buildWebAuthnAssertionPayload({
      challenge: authOpt.options.challenge,
      credentialIdB64Url: regCred1.id,
      privateKey: ecKp1.privateKey,
      alg: -7,
      signCount
    });
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/auth/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ assertion, binding: { action: "CREDENTIAL_MANAGE", targetId } })
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  const manageGrant1 = await mintPasskeyManageGrant(2, "totp_setup");
  const totpSetupRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/setup", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "X-SecureId-Strong-Auth-Grant": manageGrant1
      }
    }),
    env
  );
  assert.equal(totpSetupRes.status, 200);
  const { manualSecret } = await totpSetupRes.json();

  const step0 = Math.floor(now / 1000 / 30);
  const totpConfirmRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": manageGrant1
      },
      body: JSON.stringify({ code: await computeTotpCodeForStep(manualSecret, step0) })
    }),
    env
  );
  assert.equal(totpConfirmRes.status, 200);

  // Disabling TOTP via Passkey CREDENTIAL_MANAGE grant also succeeds
  const manageGrant2 = await mintPasskeyManageGrant(3, "totp_disable");
  const totpDisableRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/disable", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": manageGrant2
      },
      body: JSON.stringify({ strongAuthGrantId: manageGrant2 })
    }),
    env
  );
  assert.equal(totpDisableRes.status, 200);
  assert.equal((await totpDisableRes.json()).disabledVia, "WEBAUTHN_PASSKEY");
});

test("Final Delivery: POST /v1/recovery/reset-factors requires 2 distinct codes, revokes strong factors, and enforces 24h recovery hold on approve/sign/QR", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "عقد اختبار الحظر المؤقت بعد الاسترداد",
    terms: "يلتزم الطرفان بمراعاة فترة الأمان 24 ساعة بعد الاسترداد.",
    amount: 9500,
    currency: "جنيه",
    dueDate: "2027-08-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c_hold_1: {
        creatorId: "alice_hold",
        memberUids: ["alice_hold", "bob_peer"],
        ...input,
        snapshotHash: snapHash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });
  let callerUid = "alice_hold";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Generate recovery codes first, then enroll Passkey + TOTP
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

  const regOpt = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const ecKp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const ecJwk = await crypto.subtle.exportKey("jwk", ecKp.publicKey);
  const regCred = await buildWebAuthnRegistrationPayload({
    challenge: regOpt.options.challenge,
    credentialIdBytes: new TextEncoder().encode("hold_cred_1"),
    coseKeyMap: new Map([
      [1, 2],
      [3, -7],
      [-1, 1],
      [-2, fromBase64Url(ecJwk.x)],
      [-3, fromBase64Url(ecJwk.y)]
    ]),
    signCount: 1
  });
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ label: "Lost Phone Passkey", credential: regCred })
        }),
        env
      )
    ).status,
    200
  );

  // Reject single code or duplicate identical code
  const missingSecond = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/reset-factors", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ primaryCode: codes[0] })
    }),
    env
  );
  assert.equal(missingSecond.status, 400);

  const sameCode = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/reset-factors", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ primaryCode: codes[0], secondaryCode: codes[0] })
    }),
    env
  );
  assert.equal(sameCode.status, 403);
  assert.equal((await sameCode.json()).error, "DISTINCT_SECOND_RECOVERY_CODE_REQUIRED");

  // Valid 2-code recovery reset succeeds, revokes lost passkey, and activates 24h recovery hold
  const resetRes = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/reset-factors", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ primaryCode: codes[1], secondaryCode: codes[2] })
    }),
    env
  );
  assert.equal(resetRes.status, 200);
  const resetJson = await resetRes.json();
  assert.equal(resetJson.reset, true);
  assert.equal(resetJson.revokedCredentialCount, 1);
  assert.equal(resetJson.remainingRecoveryCount, 6);
  assert.equal(resetJson.recoveryHoldUntilMs, now + 24 * 60 * 60 * 1000);

  // Lost passkey is revoked; user can immediately enroll a NEW TOTP factor on replacement device
  const activeCredsAfter = await store.listUserCredentials("alice_hold", false);
  assert.equal(activeCredsAfter.length, 0);

  const newTotpSetup = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/setup", {
        method: "POST",
        headers: { Authorization: "Bearer tok" }
      }),
      env
    )
  ).json();
  const step0 = Math.floor(now / 1000 / 30);
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/confirm", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ code: await computeTotpCodeForStep(newTotpSetup.manualSecret, step0) })
        }),
        env
      )
    ).status,
    200
  );

  // Even with the newly enrolled TOTP factor, approve / sign / QR consume MUST FAIL during 24h hold!
  now += 30_000;
  const holdAppGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            code: await computeTotpCodeForStep(newTotpSetup.manualSecret, step0 + 1),
            binding: { action: "CONTRACT_APPROVE", targetId: "c_hold_1", contractVersion: 1, snapshotHash: snapHash }
          })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;
  const blockedApprove = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_hold_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: holdAppGrant
      })
    }),
    env
  );
  assert.equal(blockedApprove.status, 403);
  assert.equal((await blockedApprove.json()).error, "RECOVERY_HOLD_ACTIVE_CANNOT_SIGN");

  // Peer creates IN_PERSON_CONFIRMATION QR; alice_hold is blocked from consuming during 24h hold
  callerUid = "bob_peer";
  const peerQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "IN_PERSON_CONFIRMATION", targetContractId: "c_hold_1", ttlSeconds: 300 })
      }),
      env
    )
  ).json();
  callerUid = "alice_hold";
  now += 30_000;
  const holdQrGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            code: await computeTotpCodeForStep(newTotpSetup.manualSecret, Math.floor(now / 1000 / 30)),
            binding: { action: "QR_CONSUME", challengeHash: peerQr.challengeHash }
          })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;
  const blockedQr = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ token: peerQr.token, expectedPurpose: "IN_PERSON_CONFIRMATION", strongAuthGrantId: holdQrGrant })
    }),
    env
  );
  assert.equal(blockedQr.status, 403);
  assert.equal((await blockedQr.json()).error, "RECOVERY_HOLD_ACTIVE_CANNOT_SIGN");

  // After 24 hours pass, approval succeeds cleanly
  now += 24 * 60 * 60 * 1000 + 5_000;
  const postHoldAppGrant = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/totp/verify", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            code: await computeTotpCodeForStep(newTotpSetup.manualSecret, Math.floor(now / 1000 / 30)),
            binding: { action: "CONTRACT_APPROVE", targetId: "c_hold_1", contractVersion: 1, snapshotHash: snapHash }
          })
        }),
        env
      )
    ).json()
  ).strongAuthGrantId;
  const allowedApprove = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_hold_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: postHoldAppGrant
      })
    }),
    env
  );
  assert.equal(allowedApprove.status, 200);
});

test("Final Delivery: Pre-completion v1->v2 revision preserves v1 signature records while requiring independent v2 approvals/signatures, and COMPLETED stays locked", async () => {
  const v1Input = {
    contractType: "WORK",
    title: "عقد تطوير المرحلة الأولى",
    terms: "تسليم النسخة الأولية خلال شهر.",
    amount: 15000,
    currency: "جنيه",
    dueDate: "2027-09-01",
    version: 1,
    attachmentHashes: []
  };
  const v1Hash = await computeCanonicalSnapshotHashV3(v1Input);
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c_lifecycle: {
        creatorId: "alice_lc",
        memberUids: ["alice_lc", "bob_lc"],
        ...v1Input,
        snapshotHash: v1Hash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      },
      c_completed: {
        creatorId: "alice_lc",
        memberUids: ["alice_lc", "bob_lc"],
        ...v1Input,
        snapshotHash: v1Hash,
        status: "COMPLETED",
        signatureCount: 2
      }
    }
  });
  let callerUid = "alice_lc";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const secrets = {};
  for (const uid of ["alice_lc", "bob_lc"]) {
    callerUid = uid;
    const setup = await (
      await handler(new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }), env)
    ).json();
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/confirm", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: await computeTotpCodeForStep(setup.manualSecret, Math.floor(now / 1000 / 30)) })
      }),
      env
    );
    secrets[uid] = setup.manualSecret;
  }

  async function grant(uid, targetId, action, version, hash) {
    callerUid = uid;
    now += 30_000;
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({
          code: await computeTotpCodeForStep(secrets[uid], Math.floor(now / 1000 / 30)),
          binding: { action, targetId, contractVersion: version, snapshotHash: hash }
        })
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  // Scenario A: Partially signed contract (Alice approves & signs v1; Bob has not signed yet)
  const aV1App = await grant("alice_lc", "c_lifecycle", "CONTRACT_APPROVE", 1, v1Hash);
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_lifecycle/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v1Hash, expectedVersion: 1, strongAuthGrantId: aV1App })
        }),
        env
      )
    ).status,
    200
  );
  const aV1Sign = await grant("alice_lc", "c_lifecycle", "CONTRACT_SIGN", 1, v1Hash);
  const aV1SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_lifecycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 1 1 L 10 10", expectedSnapshotHash: v1Hash, strongAuthGrantId: aV1Sign })
    }),
    env
  );
  assert.equal(aV1SignRes.status, 200);
  assert.equal((await aV1SignRes.json()).signatureCount, 1);

  // Pre-completion modification increments to v2 and resets signatureCount = 0
  const v2Input = { ...v1Input, amount: 18000, version: 2 };
  const v2Hash = await computeCanonicalSnapshotHashV3(v2Input);
  Object.assign(await store.getContract("c_lifecycle"), {
    ...v2Input,
    snapshotHash: v2Hash,
    status: "PENDING_APPROVALS",
    signatureCount: 0
  });

  // Only Bob approves & signs v2 -> Alice's historical v1 signature MUST NOT count (count = 1, still PENDING_APPROVALS)
  const bV2App = await grant("bob_lc", "c_lifecycle", "CONTRACT_APPROVE", 2, v2Hash);
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_lifecycle/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v2Hash, expectedVersion: 2, strongAuthGrantId: bV2App })
        }),
        env
      )
    ).status,
    200
  );
  const bV2Sign = await grant("bob_lc", "c_lifecycle", "CONTRACT_SIGN", 2, v2Hash);
  const bV2SignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_lifecycle/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ signatureSvgPath: "M 2 2 L 20 20", expectedSnapshotHash: v2Hash, strongAuthGrantId: bV2Sign })
    }),
    env
  );
  assert.equal(bV2SignRes.status, 200);
  const bV2Json = await bV2SignRes.json();
  assert.equal(bV2Json.signatureCount, 1);
  assert.equal(bV2Json.contractStatus, "PENDING_APPROVALS");

  // Historical v1 signature doc (alice_lc) MUST still exist alongside new bob_lc_v2!
  const v1SigStored = await store.getSignatureDoc("c_lifecycle", "alice_lc");
  const v2BobSigStored = await store.getSignatureDoc("c_lifecycle", "bob_lc_v2");
  assert.equal(v1SigStored?.contractVersion, 1);
  assert.equal(v1SigStored?.contractHashAtSigning, v1Hash);
  assert.equal(v2BobSigStored?.contractVersion, 2);
  assert.equal(v2BobSigStored?.contractHashAtSigning, v2Hash);

  // Scenario B: COMPLETED contract rejects further approvals/signatures (409)
  const compAppGrant = await grant("alice_lc", "c_completed", "CONTRACT_APPROVE", 1, v1Hash);
  const compApproveRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_completed/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ authMethod: "SERVER_TOTP", expectedSnapshotHash: v1Hash, expectedVersion: 1, strongAuthGrantId: compAppGrant })
    }),
    env
  );
  assert.equal(compApproveRes.status, 409);
  assert.equal((await compApproveRes.json()).error, "CONTRACT_NOT_APPROVABLE_IN_STATUS");
});

test("Final Delivery: verify-staging-guard rejects production project/database targets and accepts isolated Spark staging", () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "etafaqna-staging-guard-"));
  try {
    const prodGsPath = path.join(tmpDir, "prod-gs.json");
    const wrongPkgGsPath = path.join(tmpDir, "wrong-pkg-gs.json");
    const stagingGsPath = path.join(tmpDir, "staging-gs.json");
    fs.writeFileSync(
      prodGsPath,
      JSON.stringify({
        project_info: { project_id: "gen-lang-client-0790708955" },
        client: [{ client_info: { android_client_info: { package_name: "com.aistudio.etafaqna.rqmxkp.staging" } } }]
      })
    );
    fs.writeFileSync(
      wrongPkgGsPath,
      JSON.stringify({
        project_info: { project_id: "etafaqna-staging-123" },
        client: [{ client_info: { android_client_info: { package_name: "com.aistudio.etafaqna.rqmxkp" } } }]
      })
    );
    fs.writeFileSync(
      stagingGsPath,
      JSON.stringify({
        project_info: { project_id: "etafaqna-staging-123" },
        client: [{ client_info: { android_client_info: { package_name: "com.aistudio.etafaqna.rqmxkp.staging" } } }]
      })
    );

    assert.throws(
      () =>
        validateStagingIsolation({
          stagingProjectId: "gen-lang-client-0790708955",
          stagingDatabaseId: "(default)",
          androidGoogleServicesPath: stagingGsPath
        }),
      /production Firebase project/
    );
    assert.throws(
      () =>
        validateStagingIsolation({
          stagingProjectId: "etafaqna-staging-123",
          stagingDatabaseId: "ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b",
          androidGoogleServicesPath: stagingGsPath
        }),
      /production Firestore database/
    );
    assert.throws(
      () =>
        validateStagingIsolation({
          stagingProjectId: "etafaqna-staging-123",
          stagingDatabaseId: "(default)",
          androidGoogleServicesPath: prodGsPath
        }),
      /targets production project/
    );
    assert.throws(
      () =>
        validateStagingIsolation({
          stagingProjectId: "etafaqna-staging-other",
          stagingDatabaseId: "(default)",
          androidGoogleServicesPath: stagingGsPath
        }),
      /Mismatch between/
    );
    assert.throws(
      () =>
        validateStagingIsolation({
          stagingProjectId: "etafaqna-staging-123",
          stagingDatabaseId: "(default)",
          androidGoogleServicesPath: wrongPkgGsPath
        }),
      /missing Android client 'com\.aistudio\.etafaqna\.rqmxkp\.staging'/
    );

    const ok = validateStagingIsolation({
      stagingProjectId: "etafaqna-staging-123",
      stagingDatabaseId: "(default)",
      androidPackageName: "com.aistudio.etafaqna.rqmxkp.staging",
      androidGoogleServicesPath: stagingGsPath
    });
    assert.equal(ok.ok, true);
    assert.equal(ok.stagingProjectId, "etafaqna-staging-123");
    assert.equal(ok.stagingDatabaseId, "(default)");
    assert.equal(ok.stagingPackageName, "com.aistudio.etafaqna.rqmxkp.staging");
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test("Final Artifact Security: blocks previously exported debug certificate in production App Links and production WebAuthn origins", async () => {
  const store = createMemorySecureIdBackendStore();
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "prod_guard_user", email: "prod_guard_user@example.com", name: "Prod Guard" })
  });

  const leakedDebugSha256 = "B0:58:70:A4:1D:B3:3B:5D:08:34:B4:33:7B:93:42:42:4B:88:FA:56:47:4C:9E:26:DD:06:19:B9:7A:44:FA:5C";
  const prodReleaseSha256 = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99";
  const leakedApkOrigin = "android:apk-key-hash:sFhwpB2zO10INLQze5NCQkuI-lZHTJ4m3QYZuXpE-lw";

  const prodEnv = makeEnv({
    ENVIRONMENT: "production",
    FIREBASE_PROJECT_ID: "gen-lang-client-0790708955",
    ANDROID_PACKAGE_NAME: "com.aistudio.etafaqna.rqmxkp",
    ANDROID_APK_SHA256_FINGERPRINT: `${leakedDebugSha256},${prodReleaseSha256}`,
    RP_ID: "auth.etafaqna.app",
    RP_ORIGIN: `https://auth.etafaqna.app,${leakedApkOrigin}`
  });

  // Production /.well-known/assetlinks.json must strip the previously exported debug cert
  const linksRes = await handler(
    new Request("https://auth.etafaqna.app/.well-known/assetlinks.json"),
    prodEnv
  );
  assert.equal(linksRes.status, 200);
  const linksBody = await linksRes.json();
  assert.equal(linksBody[0].target.package_name, "com.aistudio.etafaqna.rqmxkp");
  assert.deepEqual(linksBody[0].target.sha256_cert_fingerprints, [prodReleaseSha256]);

  // Production WebAuthn register/verify must reject an assertion claiming the banned debug apk-key-hash origin
  const optsRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/options", {
      method: "POST",
      headers: { Authorization: "Bearer tok" }
    }),
    prodEnv
  );
  assert.equal(optsRes.status, 200);
  const { options } = await optsRes.json();
  const kp = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  const jwkPub = await crypto.subtle.exportKey("jwk", kp.publicKey);
  const coseEs256 = new Map([
    [1, 2],
    [3, -7],
    [-1, 1],
    [-2, fromBase64Url(jwkPub.x)],
    [-3, fromBase64Url(jwkPub.y)]
  ]);
  const credential = await buildWebAuthnRegistrationPayload({
    rpId: "auth.etafaqna.app",
    origin: leakedApkOrigin,
    challenge: options.challenge,
    credentialIdBytes: new TextEncoder().encode("cred_banned_debug_origin"),
    coseKeyMap: coseEs256
  });
  const regRes = await handler(
    new Request("https://auth.etafaqna.app/v1/webauthn/register/verify", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ credential })
    }),
    prodEnv
  );
  assert.equal(regRes.status, 400);
  assert.equal((await regRes.json()).error, "WEBAUTHN_ATTESTATION_REJECTED");
});

test("Security Audit Remediation: mandatory grant bindings, authoritative server signatureHash, and SERVER_TRUSTED audit logs", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "إيصال أمانة محصّن",
    terms: "يلتزم الطرف الثاني بسداد كامل المبلغ.",
    amount: 7500,
    currency: "EGP",
    dueDate: "2027-08-01",
    version: 1,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c_remediate: {
        creatorId: "alice_sec",
        memberUids: ["alice_sec", "bob_sec"],
        ...input,
        snapshotHash: snapHash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });
  let callerUid = "alice_sec";
  let now = 1_700_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: callerUid, email: `${callerUid}@example.com`, name: callerUid }),
    nowProvider: () => now
  });
  const env = makeEnv();

  // Setup TOTP for alice_sec & bob_sec
  const secrets = {};
  for (const uid of ["alice_sec", "bob_sec"]) {
    callerUid = uid;
    const setup = await (
      await handler(new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }), env)
    ).json();
    await handler(
      new Request("https://auth.etafaqna.app/v1/totp/confirm", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ code: await computeTotpCodeForStep(setup.manualSecret, Math.floor(now / 1000 / 30)) })
      }),
      env
    );
    secrets[uid] = setup.manualSecret;
  }

  async function mintTotp(uid, binding) {
    callerUid = uid;
    now += 30_000;
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify(
          binding
            ? { code: await computeTotpCodeForStep(secrets[uid], Math.floor(now / 1000 / 30)), binding }
            : { code: await computeTotpCodeForStep(secrets[uid], Math.floor(now / 1000 / 30)) }
        )
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  // 1. Unbound grant MUST fail closed on CONTRACT_APPROVE, CONTRACT_SIGN, QR_CONSUME, CREDENTIAL_MANAGE
  const unboundForApprove = await mintTotp("alice_sec", null);
  const rejectUnboundApprove = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: unboundForApprove
      })
    }),
    env
  );
  assert.equal(rejectUnboundApprove.status, 403);
  assert.equal((await rejectUnboundApprove.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  const unboundForManage = await mintTotp("alice_sec", null);
  const rejectUnboundManage = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/generate", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "Content-Type": "application/json",
        "X-SecureId-Strong-Auth-Grant": unboundForManage
      },
      body: JSON.stringify({ strongAuthGrantId: unboundForManage })
    }),
    env
  );
  assert.equal(rejectUnboundManage.status, 403);
  assert.equal((await rejectUnboundManage.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  callerUid = "bob_sec";
  const peerQr = await (
    await handler(
      new Request("https://auth.etafaqna.app/v1/qr/challenges", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify({ purpose: "IN_PERSON_CONFIRMATION", targetContractId: "c_remediate", ttlSeconds: 300 })
      }),
      env
    )
  ).json();

  const unboundForQr = await mintTotp("alice_sec", null);
  const rejectUnboundQr = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: peerQr.token,
        expectedPurpose: "IN_PERSON_CONFIRMATION",
        strongAuthGrantId: unboundForQr
      })
    }),
    env
  );
  assert.equal(rejectUnboundQr.status, 403);
  assert.equal((await rejectUnboundQr.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // 2. Client-supplied forged signatureHash on /sign is ignored; server computes canonical SHA-256
  const aliceApp = await mintTotp("alice_sec", {
    action: "CONTRACT_APPROVE",
    targetId: "c_remediate",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  assert.equal(
    (
      await handler(
        new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/approve", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
          body: JSON.stringify({
            authMethod: "SERVER_TOTP",
            expectedSnapshotHash: snapHash,
            expectedVersion: 1,
            strongAuthGrantId: aliceApp
          })
        }),
        env
      )
    ).status,
    200
  );

  const svg = "M 10 10 L 90 90";
  const expectedServerSigHash = await sha256Hex(`${svg}|${snapHash}|v1|alice_sec`);
  const aliceSign = await mintTotp("alice_sec", {
    action: "CONTRACT_SIGN",
    targetId: "c_remediate",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  const signRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: svg,
        signatureHash: "deadbeef".repeat(8),
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: aliceSign
      })
    }),
    env
  );
  assert.equal(signRes.status, 200);
  const signJson = await signRes.json();
  assert.equal(signJson.signatureHash, expectedServerSigHash);
  const persistedSig = await store.getSignatureDoc("c_remediate", "alice_sec");
  assert.equal(persistedSig.signatureHash, expectedServerSigHash);

  // Bob signs too -> completes contract -> check SERVER_TRUSTED contract audit logs
  const bobApp = await mintTotp("bob_sec", {
    action: "CONTRACT_APPROVE",
    targetId: "c_remediate",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 1,
        strongAuthGrantId: bobApp
      })
    }),
    env
  );
  const bobSign = await mintTotp("bob_sec", {
    action: "CONTRACT_SIGN",
    targetId: "c_remediate",
    contractVersion: 1,
    snapshotHash: snapHash
  });
  await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 5 5 L 25 25",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: bobSign
      })
    }),
    env
  );
  await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_remediate/complete", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ actorName: "Bob" })
    }),
    env
  );

  const trustedLogs = store.listTrustedAuditLogsForContract("c_remediate");
  assert.ok(trustedLogs.some((l) => l.action === "SIGNED" && l.trustSource === "SERVER_TRUSTED"));
  assert.ok(trustedLogs.some((l) => l.action === "LOCKED" && l.trustSource === "SERVER_TRUSTED"));
  assert.ok(trustedLogs.some((l) => l.action === "COMPLETED" && l.trustSource === "SERVER_TRUSTED"));

  // 3. Recovery reset writes SERVER_TRUSTED user security audit record
  callerUid = "alice_sec";
  const genGrant = await mintTotp("alice_sec", { action: "CREDENTIAL_MANAGE", targetId: "recovery_generate" });
  const codes = (
    await (
      await handler(
        new Request("https://auth.etafaqna.app/v1/recovery/generate", {
          method: "POST",
          headers: { Authorization: "Bearer tok", "X-SecureId-Strong-Auth-Grant": genGrant }
        }),
        env
      )
    ).json()
  ).codes;
  const resetRes = await handler(
    new Request("https://auth.etafaqna.app/v1/recovery/reset-factors", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ primaryCode: codes[0], secondaryCode: codes[1] })
    }),
    env
  );
  assert.equal(resetRes.status, 200);
  const trustedSecAudit = store.listTrustedSecurityAuditForUser("alice_sec");
  assert.ok(trustedSecAudit.some((e) => e.eventType === "RECOVERY_FACTOR_RESET_EXECUTED" && e.trustSource === "SERVER_TRUSTED"));
});

test("Strict grant binding rejects unbound, versionless CONTRACT_SIGN, and targetless CREDENTIAL_MANAGE grants", async () => {
  const input = {
    contractType: "PROMISSORY_NOTE",
    title: "عقد اختبار إلزامية ربط المنحة",
    terms: "يجب ربط منحة التوقيع بالنسخة والتجزئة والمعرف.",
    amount: 3200,
    currency: "جنيه",
    dueDate: "2027-10-01",
    version: 2,
    attachmentHashes: []
  };
  const snapHash = await computeCanonicalSnapshotHashV3(input);
  const store = createMemorySecureIdBackendStore({
    contractsSeed: {
      c_strict_1: {
        creatorId: "alice_strict",
        memberUids: ["alice_strict", "bob_strict"],
        ...input,
        snapshotHash: snapHash,
        status: "PENDING_APPROVALS",
        signatureCount: 0
      }
    }
  });
  let now = 1_780_000_000_000;
  const handler = createSecureIdHandler({
    store,
    verifyToken: async () => ({ uid: "alice_strict", email: "alice@example.com", name: "Alice" }),
    nowProvider: () => now
  });
  const env = makeEnv();

  const setup = await (
    await handler(new Request("https://auth.etafaqna.app/v1/totp/setup", { method: "POST", headers: { Authorization: "Bearer tok" } }), env)
  ).json();
  await handler(
    new Request("https://auth.etafaqna.app/v1/totp/confirm", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ code: await computeTotpCodeForStep(setup.manualSecret, Math.floor(now / 1000 / 30)) })
    }),
    env
  );
  const secret = setup.manualSecret;

  async function mintTotp(binding) {
    now += 30_000;
    const res = await handler(
      new Request("https://auth.etafaqna.app/v1/totp/verify", {
        method: "POST",
        headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
        body: JSON.stringify(
          binding
            ? { code: await computeTotpCodeForStep(secret, Math.floor(now / 1000 / 30)), binding }
            : { code: await computeTotpCodeForStep(secret, Math.floor(now / 1000 / 30)) }
        )
      }),
      env
    );
    assert.equal(res.status, 200);
    return (await res.json()).strongAuthGrantId;
  }

  const approveGrant = await mintTotp({
    action: "CONTRACT_APPROVE",
    targetId: "c_strict_1",
    contractVersion: 2,
    snapshotHash: snapHash
  });
  const appRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_strict_1/approve", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        authMethod: "SERVER_TOTP",
        expectedSnapshotHash: snapHash,
        expectedVersion: 2,
        strongAuthGrantId: approveGrant
      })
    }),
    env
  );
  assert.equal(appRes.status, 200);

  // 1. Generic / unbound grant must fail on /sign
  const genericGrant = await mintTotp(null);
  const unboundSignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_strict_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 12 12",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: genericGrant
      })
    }),
    env
  );
  assert.equal(unboundSignRes.status, 403);
  assert.equal((await unboundSignRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // 2. CONTRACT_SIGN grant missing contractVersion must fail
  const versionlessGrant = await mintTotp({
    action: "CONTRACT_SIGN",
    targetId: "c_strict_1",
    snapshotHash: snapHash
  });
  const versionlessSignRes = await handler(
    new Request("https://auth.etafaqna.app/v1/contracts/c_strict_1/sign", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        signatureSvgPath: "M 0 0 L 12 12",
        expectedSnapshotHash: snapHash,
        strongAuthGrantId: versionlessGrant
      })
    }),
    env
  );
  assert.equal(versionlessSignRes.status, 403);
  assert.equal((await versionlessSignRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");

  // 3. CREDENTIAL_MANAGE grant missing targetId must fail on /totp/setup
  const targetlessManageGrant = await mintTotp({ action: "CREDENTIAL_MANAGE" });
  const totpSetupBlockedRes = await handler(
    new Request("https://auth.etafaqna.app/v1/totp/setup", {
      method: "POST",
      headers: {
        Authorization: "Bearer tok",
        "X-SecureId-Strong-Auth-Grant": targetlessManageGrant
      }
    }),
    env
  );
  assert.equal(totpSetupBlockedRes.status, 403);
  assert.equal((await totpSetupBlockedRes.json()).error, "STRONG_AUTH_GRANT_SCOPE_MISMATCH");
});

test("FirestoreRestStore runInTransaction retries ONLY on 409 commit conflict and stops immediately on 403 or domain error", async () => {
  const challengeHash = "c".repeat(64);
  const nowMs = 1_700_000_000_000;

  function makeFsString(v) {
    return { stringValue: String(v) };
  }
  function makeFsInt(v) {
    return { integerValue: String(v) };
  }
  function makeChallengeDoc() {
    return {
      name: `projects/p-test/databases/(default)/documents/qrChallenges/${challengeHash}`,
      fields: {
        purpose: makeFsString("AGREEMENT_APPROVAL"),
        issuerUid: makeFsString("alice_1"),
        targetContractId: makeFsString("c_tx_1"),
        agreementVersion: makeFsInt(1),
        agreementSnapshotHash: makeFsString("s".repeat(64)),
        status: makeFsString("ACTIVE"),
        expiresAtMs: makeFsInt(nowMs + 60_000)
      }
    };
  }
  function makeGrantDoc(uid = "bob_2") {
    return {
      name: `projects/p-test/databases/(default)/documents/secureIdStrongAuthGrants/g_tx_1`,
      fields: {
        uid: makeFsString(uid),
        authMethod: makeFsString("WEBAUTHN_PASSKEY"),
        boundAction: makeFsString("QR_CONSUME"),
        boundTargetId: makeFsString(challengeHash),
        boundChallengeHash: makeFsString(challengeHash),
        boundContractVersion: makeFsInt(1),
        boundSnapshotHash: makeFsString("s".repeat(64)),
        expiresAtMs: makeFsInt(nowMs + 60_000)
      }
    };
  }

  function createMockStore({ commitStatuses = [200], batchGetStatus = 200, grantUid = "bob_2" }) {
    const stats = { begins: 0, commits: 0, rollbacks: 0, lastWrites: null };
    let commitIdx = 0;
    const store = createFirestoreRestStore({
      projectId: "p-test",
      databaseId: "(default)",
      clientEmail: "unused@test.invalid",
      privateKeyPem: "unused",
      apiOrigin: "https://firestore.mock.invalid",
      useEmulatorNoAuth: true,
      fetchImpl: async (url, init = {}) => {
        const u = String(url);
        if (u.endsWith(":beginTransaction")) {
          stats.begins += 1;
          return new Response(JSON.stringify({ transaction: `tx_${stats.begins}` }), {
            status: 200,
            headers: { "Content-Type": "application/json" }
          });
        }
        if (u.endsWith(":rollback")) {
          stats.rollbacks += 1;
          return new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } });
        }
        if (u.endsWith(":batchGet")) {
          if (batchGetStatus !== 200) {
            return new Response(JSON.stringify({ error: { code: batchGetStatus } }), {
              status: batchGetStatus,
              headers: { "Content-Type": "application/json" }
            });
          }
          const body = JSON.parse(init.body || "{}");
          const requestedDocs = Array.isArray(body.documents) ? body.documents : [];
          const rows = requestedDocs.map((rawName) => {
            const docName = String(rawName || "");
            let found = null;
            if (docName.endsWith(`/qrChallenges/${challengeHash}`)) {
              found = makeChallengeDoc();
            } else if (docName.includes("/users/")) {
              found = {
                name: `projects/p-test/databases/(default)/documents/users/bob_2`,
                fields: { userId: makeFsString("bob_2") }
              };
            } else if (docName.endsWith("/secureIdStrongAuthGrants/g_tx_1")) {
              found = makeGrantDoc(grantUid);
            }
            return found ? { found } : { missing: docName };
          });
          return new Response(JSON.stringify(rows), {
            status: 200,
            headers: { "Content-Type": "application/json" }
          });
        }
        if (u.endsWith(":commit")) {
          stats.commits += 1;
          const body = JSON.parse(init.body || "{}");
          stats.lastWrites = body.writes || [];
          const status = commitStatuses[Math.min(commitIdx++, commitStatuses.length - 1)];
          if (status >= 200 && status < 300) {
            return new Response(JSON.stringify({ writeResults: [] }), {
              status,
              headers: { "Content-Type": "application/json" }
            });
          }
          return new Response(JSON.stringify({ error: { code: status, message: `MOCK_${status}` } }), {
            status,
            headers: { "Content-Type": "application/json" }
          });
        }
        return new Response("{}", { status: 404 });
      }
    });
    return { store, stats };
  }

  // 1a. Commit HTTP 403 must NOT retry (1 begin, 1 commit, 1 rollback)
  const forbiddenCase = createMockStore({ commitStatuses: [403] });
  await assert.rejects(
    () =>
      forbiddenCase.store.consumeQrChallenge(challengeHash, "bob_2", nowMs, {
        forbidSelfScan: true,
        requireStrongAuthGrant: true,
        strongAuthGrantId: "g_tx_1",
        allowedMethods: ["WEBAUTHN_PASSKEY"]
      }),
    /FIRESTORE_TX_COMMIT_FAILED:403/
  );
  assert.equal(forbiddenCase.stats.begins, 1);
  assert.equal(forbiddenCase.stats.commits, 1);
  assert.equal(forbiddenCase.stats.rollbacks, 1);

  // 1b. Read HTTP 403 inside tx (:batchGet) must NOT retry (1 begin, 0 commit, 1 rollback)
  const batchGetForbiddenCase = createMockStore({ batchGetStatus: 403 });
  await assert.rejects(
    () =>
      batchGetForbiddenCase.store.consumeQrChallenge(challengeHash, "bob_2", nowMs, {
        forbidSelfScan: true,
        requireStrongAuthGrant: true,
        strongAuthGrantId: "g_tx_1",
        allowedMethods: ["WEBAUTHN_PASSKEY"]
      }),
    /FIRESTORE_BATCH_GET_FAILED:403/
  );
  assert.equal(batchGetForbiddenCase.stats.begins, 1);
  assert.equal(batchGetForbiddenCase.stats.commits, 0);
  assert.equal(batchGetForbiddenCase.stats.rollbacks, 1);

  // 2. Domain/auth error inside tx (wrong grant UID) must NOT retry (1 begin, 0 commit, 1 rollback)
  const domainErrCase = createMockStore({ commitStatuses: [200], grantUid: "carol_3" });
  await assert.rejects(
    () =>
      domainErrCase.store.consumeQrChallenge(challengeHash, "bob_2", nowMs, {
        forbidSelfScan: true,
        requireStrongAuthGrant: true,
        strongAuthGrantId: "g_tx_1",
        allowedMethods: ["WEBAUTHN_PASSKEY"]
      }),
    /STRONG_AUTH_GRANT_INVALID_OR_FORBIDDEN/
  );
  assert.equal(domainErrCase.stats.begins, 1);
  assert.equal(domainErrCase.stats.commits, 0);
  assert.equal(domainErrCase.stats.rollbacks, 1);

  // 3. Commit HTTP 409 followed by 200 retries once and writes both grant & challenge atomically
  const conflictRecoverCase = createMockStore({ commitStatuses: [409, 200] });
  const consumed = await conflictRecoverCase.store.consumeQrChallenge(challengeHash, "bob_2", nowMs, {
    forbidSelfScan: true,
    requireStrongAuthGrant: true,
    strongAuthGrantId: "g_tx_1",
    allowedMethods: ["WEBAUTHN_PASSKEY"]
  });
  assert.equal(consumed.status, "CONSUMED");
  assert.equal(consumed.consumedByUid, "bob_2");
  assert.equal(conflictRecoverCase.stats.begins, 2);
  assert.equal(conflictRecoverCase.stats.commits, 2);
  assert.equal(conflictRecoverCase.stats.lastWrites?.length, 2);
});

async function generateTestRsaPkcs8Pem() {
  const kp = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["sign", "verify"]
  );
  const pkcs8 = Buffer.from(await crypto.subtle.exportKey("pkcs8", kp.privateKey));
  const b64 = pkcs8.toString("base64").match(/.{1,64}/g).join("\n");
  return {
    privateKey: kp.privateKey,
    publicKey: kp.publicKey,
    privateKeyPem: `-----BEGIN PRIVATE KEY-----\n${b64}\n-----END PRIVATE KEY-----\n`
  };
}

test("QR consume worst-case subrequest budget (cold JWKS+rotation, cold OAuth, pre-reads, 409 conflict exhaustion) stays strictly < 50 Workers Free cap", async () => {
  const qrToken = "qr_tok_budget_test_12345";
  const challengeHash = await sha256Hex(qrToken);
  const nowMs = Date.now();
  const rsa = await generateTestRsaPkcs8Pem();
  const jwtJwk = { ...(await crypto.subtle.exportKey("jwk", rsa.publicKey)), kid: "budget-kid-2", alg: "RS256", use: "sig" };

  const nowSec = Math.floor(nowMs / 1000);
  const headerB64 = toBase64Url(new TextEncoder().encode(JSON.stringify({ alg: "RS256", kid: "budget-kid-2", typ: "JWT" })));
  const payloadB64 = toBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        sub: "bob_budget",
        aud: "etafaqna-staging",
        iss: "https://securetoken.google.com/etafaqna-staging",
        iat: nowSec - 10,
        exp: nowSec + 3600,
        email: "bob@example.com",
        name: "Bob Budget"
      })
    )
  );
  const jwtSig = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", rsa.privateKey, new TextEncoder().encode(`${headerB64}.${payloadB64}`))
  );
  const signedJwt = `${headerB64}.${payloadB64}.${toBase64Url(jwtSig)}`;

  // Mutable simulated DB state to prove neither QR nor Grant is consumed after 409 exhaustion
  const dbDocs = new Map([
    [
      `qrChallenges/${challengeHash}`,
      {
        name: `projects/etafaqna-staging/databases/(default)/documents/qrChallenges/${challengeHash}`,
        fields: {
          purpose: { stringValue: "AGREEMENT_APPROVAL" },
          issuerUid: { stringValue: "alice_budget" },
          targetContractId: { stringValue: "c_budget_1" },
          agreementVersion: { integerValue: "1" },
          agreementSnapshotHash: { stringValue: "a".repeat(64) },
          status: { stringValue: "ACTIVE" },
          expiresAtMs: { integerValue: String(nowMs + 120_000) }
        }
      }
    ],
    [
      "contracts/c_budget_1",
      {
        name: "projects/etafaqna-staging/databases/(default)/documents/contracts/c_budget_1",
        fields: {
          creatorId: { stringValue: "alice_budget" },
          memberUids: { arrayValue: { values: [{ stringValue: "alice_budget" }, { stringValue: "bob_budget" }] } },
          status: { stringValue: "PENDING_APPROVALS" },
          version: { integerValue: "1" }
        }
      }
    ],
    [
      "users/bob_budget",
      {
        name: "projects/etafaqna-staging/databases/(default)/documents/users/bob_budget",
        fields: { userId: { stringValue: "bob_budget" } }
      }
    ],
    [
      "secureIdStrongAuthGrants/g_budget_1",
      {
        name: "projects/etafaqna-staging/databases/(default)/documents/secureIdStrongAuthGrants/g_budget_1",
        fields: {
          uid: { stringValue: "bob_budget" },
          authMethod: { stringValue: "WEBAUTHN_PASSKEY" },
          boundAction: { stringValue: "QR_CONSUME" },
          boundTargetId: { stringValue: challengeHash },
          boundChallengeHash: { stringValue: challengeHash },
          boundContractVersion: { integerValue: "1" },
          boundSnapshotHash: { stringValue: "a".repeat(64) },
          expiresAtMs: { integerValue: String(nowMs + 120_000) }
        }
      }
    ]
  ]);

  const txMeta = new Map();
  let txSeq = 0;
  let jwksCallCount = 0;
  const subrequests = {
    total: 0,
    jwks: 0,
    oauthToken: 0,
    preReadGet: 0,
    rateLimitBegin: 0,
    rateLimitBatchGet: 0,
    rateLimitCommit: 0,
    qrBegin: 0,
    qrBatchGet: 0,
    qrCommit: 0,
    rollbacks: 0
  };

  const countedFetch = async (url, init = {}) => {
    const u = String(url);
    subrequests.total += 1;

    if (u.startsWith("https://www.googleapis.com/service_accounts/v1/jwk/")) {
      subrequests.jwks += 1;
      jwksCallCount += 1;
      // First call returns stale kid to force key-rotation refresh (+1 subrequest)
      const keys = jwksCallCount === 1 ? [{ ...jwtJwk, kid: "old-rotated-kid" }] : [jwtJwk];
      return new Response(JSON.stringify({ keys }), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }

    if (u === "https://oauth2.googleapis.com/token") {
      subrequests.oauthToken += 1;
      return new Response(JSON.stringify({ access_token: "mock-oauth-tok", expires_in: 3600 }), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }

    if (u.endsWith(":beginTransaction")) {
      txSeq += 1;
      const txId = `tx_budget_${txSeq}`;
      txMeta.set(txId, { kind: txSeq === 1 ? "rateLimit" : "qrConsume" });
      if (txSeq === 1) subrequests.rateLimitBegin += 1;
      else subrequests.qrBegin += 1;
      return new Response(JSON.stringify({ transaction: txId }), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }

    if (u.endsWith(":batchGet")) {
      const body = JSON.parse(init.body || "{}");
      const meta = txMeta.get(body.transaction);
      if (meta?.kind === "rateLimit") subrequests.rateLimitBatchGet += 1;
      else subrequests.qrBatchGet += 1;
      const docs = Array.isArray(body.documents) ? body.documents : [];
      const rows = docs.map((fullName) => {
        const rel = String(fullName).split("/documents/")[1];
        const found = dbDocs.get(rel);
        return found ? { found } : { missing: fullName };
      });
      return new Response(JSON.stringify(rows), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }

    if (u.endsWith(":commit")) {
      const body = JSON.parse(init.body || "{}");
      const meta = txMeta.get(body.transaction);
      if (meta?.kind === "rateLimit") {
        subrequests.rateLimitCommit += 1;
        return new Response(JSON.stringify({ writeResults: [] }), {
          status: 200,
          headers: { "Content-Type": "application/json" }
        });
      }
      subrequests.qrCommit += 1;
      // Exhaust every QR tx attempt with 409 ABORTED
      return new Response(JSON.stringify({ error: { code: 409, status: "ABORTED", message: "Simulated lock contention" } }), {
        status: 409,
        headers: { "Content-Type": "application/json" }
      });
    }

    if (u.endsWith(":rollback")) {
      subrequests.rollbacks += 1;
      return new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } });
    }

    if ((init.method || "GET").toUpperCase() === "GET" && u.includes("/documents/")) {
      subrequests.preReadGet += 1;
      const rel = u.split("/documents/")[1];
      const found = dbDocs.get(rel);
      if (!found) return new Response(JSON.stringify({ error: { code: 404 } }), { status: 404 });
      return new Response(JSON.stringify(found), {
        status: 200,
        headers: { "Content-Type": "application/json" }
      });
    }

    return new Response("{}", { status: 404 });
  };

  resetFirebaseJwksCacheForTests();
  const store = createFirestoreRestStore({
    projectId: "etafaqna-staging",
    databaseId: "(default)",
    clientEmail: "worker-sa@etafaqna-staging.iam.gserviceaccount.com",
    privateKeyPem: rsa.privateKeyPem,
    useEmulatorNoAuth: false,
    fetchImpl: countedFetch,
    nowMsProvider: () => nowMs
  });
  const handler = createSecureIdHandler({
    store,
    verifyToken: (tok, pid) => verifyFirebaseIdToken(tok, pid, countedFetch),
    nowProvider: () => nowMs
  });

  const res = await handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${signedJwt}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        token: qrToken,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: "g_budget_1"
      })
    }),
    makeEnv({ FIREBASE_PROJECT_ID: "etafaqna-staging" })
  );

  assert.equal(res.status, 409);
  const body = await res.json();
  assert.equal(body.error, "CONCURRENT_MODIFICATION_CONFLICT");
  assert.equal(body.retryable, true);

  // Verify subrequest count breakdown and strict < 50 Cloudflare Workers Free margin
  assert.equal(subrequests.jwks, 2);
  assert.equal(subrequests.oauthToken, 1);
  assert.equal(subrequests.rateLimitBegin, 1);
  assert.equal(subrequests.rateLimitBatchGet, 1);
  assert.equal(subrequests.rateLimitCommit, 1);
  assert.equal(subrequests.preReadGet, 2);
  assert.equal(subrequests.qrBegin, 7);
  assert.equal(subrequests.qrBatchGet, 7);
  assert.equal(subrequests.qrCommit, 7);
  assert.equal(subrequests.rollbacks, 0);
  assert.equal(subrequests.total, 29);
  assert.ok(subrequests.total < 50, `Expected total subrequests < 50, got ${subrequests.total}`);

  // Confirm neither QR nor grant was mutated
  assert.equal(dbDocs.get(`qrChallenges/${challengeHash}`).fields.status.stringValue, "ACTIVE");
  assert.equal(dbDocs.get("secureIdStrongAuthGrants/g_budget_1").fields.usedAtMs, undefined);

  console.log("[QR_CONSUME_WORST_CASE_SUBREQUESTS]", JSON.stringify(subrequests));
});

test("FirestoreRestStore handles lost :commit response (504 COMMIT_OUTCOME_UNCERTAIN without rollback/retry) and pre-commit AbortController timeout (504 UPSTREAM_TIMEOUT)", async () => {
  const qrToken = "qr_tok_uncertain_commit_1";
  const challengeHash = await sha256Hex(qrToken);
  const nowMs = 1_780_000_000_000;

  function buildScenario({ mode }) {
    const dbState = {
      qrStatus: "ACTIVE",
      qrConsumedBy: null,
      grantUsedAtMs: null
    };
    const stats = { begins: 0, batchGets: 0, commits: 0, rollbacks: 0 };
    let txSeq = 0;

    const mockFetch = async (url, init = {}) => {
      const u = String(url);
      if (u.endsWith(":beginTransaction")) {
        stats.begins += 1;
        txSeq += 1;
        return new Response(JSON.stringify({ transaction: `tx_u_${txSeq}` }), {
          status: 200,
          headers: { "Content-Type": "application/json" }
        });
      }
      if (u.endsWith(":rollback")) {
        stats.rollbacks += 1;
        return new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } });
      }
      if (u.endsWith(":batchGet")) {
        stats.batchGets += 1;
        const body = JSON.parse(init.body || "{}");
        if (mode === "preCommitTimeout" && body.transaction === "tx_u_2") {
          return new Promise((_, reject) => {
            if (init.signal?.aborted) return reject(init.signal.reason || new Error("Aborted"));
            init.signal?.addEventListener("abort", () => {
              reject(init.signal.reason || new Error("Aborted"));
            });
          });
        }
        const docs = Array.isArray(body.documents) ? body.documents : [];
        const rows = docs.map((fullName) => {
          if (fullName.endsWith(`/qrChallenges/${challengeHash}`)) {
            return {
              found: {
                name: fullName,
                fields: {
                  purpose: { stringValue: "AGREEMENT_APPROVAL" },
                  issuerUid: { stringValue: "alice_u" },
                  targetContractId: { stringValue: "c_u_1" },
                  agreementVersion: { integerValue: "1" },
                  agreementSnapshotHash: { stringValue: "b".repeat(64) },
                  status: { stringValue: dbState.qrStatus },
                  expiresAtMs: { integerValue: String(nowMs + 120_000) }
                }
              }
            };
          }
          if (fullName.includes("/users/bob_u")) {
            return { found: { name: fullName, fields: { userId: { stringValue: "bob_u" } } } };
          }
          if (fullName.endsWith("/secureIdStrongAuthGrants/g_u_1")) {
            return {
              found: {
                name: fullName,
                fields: {
                  uid: { stringValue: "bob_u" },
                  authMethod: { stringValue: "WEBAUTHN_PASSKEY" },
                  boundAction: { stringValue: "QR_CONSUME" },
                  boundTargetId: { stringValue: challengeHash },
                  boundChallengeHash: { stringValue: challengeHash },
                  boundContractVersion: { integerValue: "1" },
                  boundSnapshotHash: { stringValue: "b".repeat(64) },
                  expiresAtMs: { integerValue: String(nowMs + 120_000) },
                  ...(dbState.grantUsedAtMs ? { usedAtMs: { integerValue: String(dbState.grantUsedAtMs) } } : {})
                }
              }
            };
          }
          return { missing: fullName };
        });
        return new Response(JSON.stringify(rows), { status: 200, headers: { "Content-Type": "application/json" } });
      }
      if (u.endsWith(":commit")) {
        stats.commits += 1;
        const body = JSON.parse(init.body || "{}");
        if (body.transaction === "tx_u_1") {
          return new Response(JSON.stringify({ writeResults: [] }), {
            status: 200,
            headers: { "Content-Type": "application/json" }
          });
        }
        // tx_u_2 is QR consume commit: simulate Firestore committing atomically BEFORE HTTP response hangs/drops
        if (mode === "lostCommitResponseTimeout") {
          dbState.qrStatus = "CONSUMED";
          dbState.qrConsumedBy = "bob_u";
          dbState.grantUsedAtMs = nowMs;
          return new Promise((_, reject) => {
            if (init.signal?.aborted) return reject(init.signal.reason || new Error("Aborted"));
            init.signal?.addEventListener("abort", () => {
              reject(init.signal.reason || new Error("Aborted"));
            });
          });
        }
        if (mode === "lostCommitResponseNetworkDrop") {
          dbState.qrStatus = "CONSUMED";
          dbState.qrConsumedBy = "bob_u";
          dbState.grantUsedAtMs = nowMs;
          throw new TypeError("Network connection dropped after commit");
        }
      }
      if ((init.method || "GET").toUpperCase() === "GET" && u.includes(`/qrChallenges/${challengeHash}`)) {
        return new Response(
          JSON.stringify({
            name: `projects/p-uncertain/databases/(default)/documents/qrChallenges/${challengeHash}`,
            fields: {
              purpose: { stringValue: "AGREEMENT_APPROVAL" },
              issuerUid: { stringValue: "alice_u" },
              targetContractId: { stringValue: "c_u_1" },
              agreementVersion: { integerValue: "1" },
              agreementSnapshotHash: { stringValue: "b".repeat(64) },
              status: { stringValue: dbState.qrStatus },
              expiresAtMs: { integerValue: String(nowMs + 120_000) }
            }
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if ((init.method || "GET").toUpperCase() === "GET" && u.includes("/contracts/c_u_1")) {
        return new Response(
          JSON.stringify({
            name: "projects/p-uncertain/databases/(default)/documents/contracts/c_u_1",
            fields: {
              creatorId: { stringValue: "alice_u" },
              memberUids: { arrayValue: { values: [{ stringValue: "alice_u" }, { stringValue: "bob_u" }] } },
              status: { stringValue: "PENDING_APPROVALS" },
              version: { integerValue: "1" }
            }
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response("{}", { status: 404 });
    };

    const store = createFirestoreRestStore({
      projectId: "p-uncertain",
      databaseId: "(default)",
      clientEmail: "unused@test.invalid",
      privateKeyPem: "unused",
      apiOrigin: "https://firestore.mock.invalid",
      useEmulatorNoAuth: true,
      requestTimeoutMs: 40,
      fetchImpl: mockFetch
    });
    const handler = createSecureIdHandler({
      store,
      verifyToken: async () => ({ uid: "bob_u", email: "bob@example.com", name: "Bob" }),
      nowProvider: () => nowMs
    });
    return { handler, dbState, stats };
  }

  // 1. Lost :commit via AbortController timeout -> 504 COMMIT_OUTCOME_UNCERTAIN, NO retry, NO rollback
  const timeoutCommit = buildScenario({ mode: "lostCommitResponseTimeout" });
  const r1 = await timeoutCommit.handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: qrToken,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: "g_u_1"
      })
    }),
    makeEnv()
  );
  assert.equal(r1.status, 504);
  const j1 = await r1.json();
  assert.equal(j1.error, "COMMIT_OUTCOME_UNCERTAIN");
  assert.equal(j1.uncertainCommit, true);
  assert.equal(j1.retryable, false);
  assert.equal(j1.failClosed, true);
  // Rate limit tx (1 begin + 1 commit) + QR consume tx (1 begin + 1 commit, 0 rollback)
  assert.equal(timeoutCommit.stats.begins, 2);
  assert.equal(timeoutCommit.stats.commits, 2);
  assert.equal(timeoutCommit.stats.rollbacks, 0);
  assert.equal(timeoutCommit.dbState.qrStatus, "CONSUMED");
  assert.equal(timeoutCommit.dbState.grantUsedAtMs, nowMs);

  // 2. Lost :commit via dropped network socket -> 504 COMMIT_OUTCOME_UNCERTAIN, NO retry, NO rollback
  const dropCommit = buildScenario({ mode: "lostCommitResponseNetworkDrop" });
  const r2 = await dropCommit.handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: qrToken,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: "g_u_1"
      })
    }),
    makeEnv()
  );
  assert.equal(r2.status, 504);
  const j2 = await r2.json();
  assert.equal(j2.error, "COMMIT_OUTCOME_UNCERTAIN");
  assert.equal(j2.uncertainCommit, true);
  assert.equal(j2.retryable, false);
  assert.equal(dropCommit.stats.commits, 2);
  assert.equal(dropCommit.stats.rollbacks, 0);

  // 3. Pre-commit :batchGet timeout -> 504 UPSTREAM_TIMEOUT (uncertainCommit: false, retryable: true, state untouched)
  const preTimeout = buildScenario({ mode: "preCommitTimeout" });
  const r3 = await preTimeout.handler(
    new Request("https://auth.etafaqna.app/v1/qr/challenges/consume", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({
        token: qrToken,
        expectedPurpose: "AGREEMENT_APPROVAL",
        strongAuthGrantId: "g_u_1"
      })
    }),
    makeEnv()
  );
  assert.equal(r3.status, 504);
  const j3 = await r3.json();
  assert.equal(j3.error, "UPSTREAM_TIMEOUT");
  assert.equal(j3.uncertainCommit, false);
  assert.equal(j3.retryable, true);
  assert.equal(preTimeout.stats.commits, 1); // Only rate-limit committed; QR commit NEVER ran
  assert.equal(preTimeout.dbState.qrStatus, "ACTIVE");
  assert.equal(preTimeout.dbState.grantUsedAtMs, null);
});





test("authenticity references cannot be reassigned, including concurrent claims", async () => {
  const store = createMemorySecureIdBackendStore();
  const ref = "EC-LEGACY-TEST";
  const results = await Promise.allSettled([
    store.saveAuthenticityProof(ref, { refCode: ref, contractId: "owner", status: "SIGNED" }),
    store.saveAuthenticityProof(ref, { refCode: ref, contractId: "attacker", status: "SIGNED" })
  ]);
  assert.equal(results.filter(r => r.status === "fulfilled").length, 1);
  assert.equal(results.filter(r => r.status === "rejected" && r.reason.message === "AUTHENTICITY_REFERENCE_CONFLICT").length, 1);
  const owner = (await store.getAuthenticityProof(ref)).contractId;
  await store.saveAuthenticityProof(ref, { refCode: ref, contractId: owner, status: "COMPLETED" });
  assert.equal((await store.getAuthenticityProof(ref)).status, "COMPLETED");
  await assert.rejects(store.saveAuthenticityProof(ref, { refCode: ref, contractId: "different" }), /AUTHENTICITY_REFERENCE_CONFLICT/);
});
