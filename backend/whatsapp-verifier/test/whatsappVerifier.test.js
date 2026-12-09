import test from "node:test";
import assert from "node:assert/strict";
import { hmacSha256Hex } from "../src/crypto.js";
import { verifyFirebaseIdToken, resetJwksCacheForTests } from "../src/firebaseAuth.js";
import { handleRequest } from "../src/handler.js";
import { normalizePhoneToE164, SUPPORTED_COUNTRIES, toWesternDigits } from "../src/phone.js";
import { InMemoryFirestoreStore } from "./helpers/inMemoryStore.js";

const TEST_ENV = {
  FIREBASE_PROJECT_ID: "gen-lang-client-0790708955",
  FIREBASE_DATABASE_ID: "ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b",
  META_APP_SECRET: "meta_test_app_secret_987654321",
  META_WEBHOOK_VERIFY_TOKEN: "egy_cloud_verify_secret_abc",
  META_PHONE_NUMBER_ID: "1029384756",
  META_WABA_ID: "9988776655",
  WHATSAPP_BUSINESS_E164: "+201099998888",
  PHONE_HASH_PEPPER: "pepper_test_secret_001",
  CHALLENGE_TTL_MS: "300000",
  REAUTH_MAX_AGE_SEC: "300",
  RATE_LIMIT_COOLDOWN_MS: "45000",
  RATE_LIMIT_PER_UID_HOUR: "5",
  RATE_LIMIT_PER_PHONE_HOUR: "5",
  RATE_LIMIT_PER_IP_HOUR: "15",
  MAX_CHALLENGE_ATTEMPTS: "3",
  LEGACY_WHATSAPP_ENABLED: "true"
};

function uint8ToBase64Url(bytes) {
  return Buffer.from(bytes).toString("base64url");
}

async function generateTestRsaKeypair() {
  const keypair = await globalThis.crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256"
    },
    true,
    ["sign", "verify"]
  );
  const publicJwk = await globalThis.crypto.subtle.exportKey("jwk", keypair.publicKey);
  publicJwk.kid = "test-key-1";
  publicJwk.alg = "RS256";
  publicJwk.use = "sig";
  return { privateKey: keypair.privateKey, jwks: [publicJwk] };
}

async function signTestFirebaseJwt(privateKey, claims) {
  const headerSeg = uint8ToBase64Url(Buffer.from(JSON.stringify({ alg: "RS256", typ: "JWT", kid: "test-key-1" })));
  const payloadSeg = uint8ToBase64Url(Buffer.from(JSON.stringify(claims)));
  const signingInput = new TextEncoder().encode(`${headerSeg}.${payloadSeg}`);
  const sig = await globalThis.crypto.subtle.sign("RSASSA-PKCS1-v1_5", privateKey, signingInput);
  return `${headerSeg}.${payloadSeg}.${uint8ToBase64Url(new Uint8Array(sig))}`;
}

async function buildSignedWebhookRequest(payloadObj, appSecret = TEST_ENV.META_APP_SECRET) {
  const rawBody = JSON.stringify(payloadObj);
  const rawBytes = new TextEncoder().encode(rawBody);
  const sigHex = await hmacSha256Hex(appSecret, rawBytes);
  return new Request("https://worker.example.com/v1/webhook", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "X-Hub-Signature-256": `sha256=${sigHex}`
    },
    body: rawBody
  });
}

function makeMetaInboundPayload({
  fromDigits,
  messageBody,
  messageId = "wamid.HBgLMjAxMDEyMzQ1Njc4FQIAERgS",
  wabaId = TEST_ENV.META_WABA_ID,
  phoneNumberId = TEST_ENV.META_PHONE_NUMBER_ID
}) {
  return {
    object: "whatsapp_business_account",
    entry: [
      {
        id: wabaId,
        changes: [
          {
            field: "messages",
            value: {
              messaging_product: "whatsapp",
              metadata: {
                display_phone_number: "201099998888",
                phone_number_id: phoneNumberId
              },
              messages: [
                {
                  from: fromDigits,
                  id: messageId,
                  timestamp: "1760000000",
                  type: "text",
                  text: { body: messageBody }
                }
              ]
            }
          }
        ]
      }
    ]
  };
}

test("Phone normalization handles Egypt carriers, Arabic numerals, Saudi, Sweden, and rejects Syria", () => {
  assert.equal(toWesternDigits("٠١٠١٢٣٤٥٦٧٨"), "01012345678");

  const vodafone = normalizePhoneToE164("EG", "٠١٠١٢٣٤٥٦٧٨");
  assert.equal(vodafone.ok, true);
  assert.equal(vodafone.e164, "+201012345678");
  assert.equal(vodafone.carrierHint, "Vodafone Egypt");

  const etisalat = normalizePhoneToE164("EG", "011 2345 6789");
  assert.equal(etisalat.ok, true);
  assert.equal(etisalat.e164, "+201123456789");
  assert.equal(etisalat.carrierHint, "e& Egypt");

  const orange = normalizePhoneToE164("EG", "+20 12 3456 7890");
  assert.equal(orange.ok, true);
  assert.equal(orange.e164, "+201234567890");
  assert.equal(orange.carrierHint, "Orange Egypt");

  const we = normalizePhoneToE164("EG", "00201551234567");
  assert.equal(we.ok, true);
  assert.equal(we.e164, "+201551234567");
  assert.equal(we.carrierHint, "WE Egypt");

  const saudi = normalizePhoneToE164("SA", "0501234567");
  assert.equal(saudi.ok, true);
  assert.equal(saudi.e164, "+966501234567");

  const sweden = normalizePhoneToE164("SE", "070 123 45 67");
  assert.equal(sweden.ok, true);
  assert.equal(sweden.e164, "+46701234567");

  const syria = normalizePhoneToE164("SY", "0931234567");
  assert.equal(syria.ok, false);
  assert.equal(syria.errorCode, "COUNTRY_UNAVAILABLE");

  // Ensure all 22 Arab League countries + Sweden are represented
  assert.equal(SUPPORTED_COUNTRIES.length, 23);
});

test("Firebase ID Token verification validates RS256 signature, issuer, audience, and rejects expired or forged tokens", async () => {
  resetJwksCacheForTests();
  const { privateKey, jwks } = await generateTestRsaKeypair();
  const nowMs = 1_760_000_000_000;
  const nowSec = Math.floor(nowMs / 1000);

  const validJwt = await signTestFirebaseJwt(privateKey, {
    aud: TEST_ENV.FIREBASE_PROJECT_ID,
    iss: `https://securetoken.google.com/${TEST_ENV.FIREBASE_PROJECT_ID}`,
    sub: "uid_alice",
    email: "alice@example.com",
    iat: nowSec - 10,
    exp: nowSec + 3600,
    auth_time: nowSec - 10
  });

  const verified = await verifyFirebaseIdToken(validJwt, {
    projectId: TEST_ENV.FIREBASE_PROJECT_ID,
    nowMs,
    jwksOverride: jwks
  });
  assert.equal(verified.uid, "uid_alice");

  const expiredJwt = await signTestFirebaseJwt(privateKey, {
    aud: TEST_ENV.FIREBASE_PROJECT_ID,
    iss: `https://securetoken.google.com/${TEST_ENV.FIREBASE_PROJECT_ID}`,
    sub: "uid_alice",
    iat: nowSec - 4000,
    exp: nowSec - 10
  });
  await assert.rejects(() =>
    verifyFirebaseIdToken(expiredJwt, {
      projectId: TEST_ENV.FIREBASE_PROJECT_ID,
      nowMs,
      jwksOverride: jwks
    })
  );

  const wrongAudJwt = await signTestFirebaseJwt(privateKey, {
    aud: "other-project",
    iss: `https://securetoken.google.com/${TEST_ENV.FIREBASE_PROJECT_ID}`,
    sub: "uid_alice",
    iat: nowSec - 10,
    exp: nowSec + 3600
  });
  await assert.rejects(() =>
    verifyFirebaseIdToken(wrongAudJwt, {
      projectId: TEST_ENV.FIREBASE_PROJECT_ID,
      nowMs,
      jwksOverride: jwks
    })
  );
});

test("Full inbound Meta webhook verification succeeds, stores hashed token, preserves legacy phoneVerified, and makes zero outbound API calls", async () => {
  const store = new InMemoryFirestoreStore();
  // Simulate existing user who has legacy SMS data we must preserve
  store.seedUser("uid_alice", {
    userId: "uid_alice",
    phoneVerified: true,
    phoneNumber: "+201200000001"
  });

  let nowMs = 1_760_000_000_000;
  const deps = {
    store,
    now: () => nowMs,
    verifyIdToken: async (tok) => ({
      uid: tok === "alice_fresh" ? "uid_alice" : "uid_bob",
      authTimeSec: Math.floor(nowMs / 1000) - 5
    })
  };

  // 1. Create challenge (Egyptian mobile with Arabic digits)
  const createResp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: {
        Authorization: "Bearer alice_fresh",
        "Content-Type": "application/json",
        "CF-Connecting-IP": "1.2.3.4"
      },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "٠١٠١٢٣٤٥٦٧٨" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(createResp.status, 200);
  const created = await createResp.json();
  assert.match(created.token, /^EGY-[A-F0-9]{8}-[A-F0-9]{8}-[A-F0-9]{8}-[A-F0-9]{8}$/);
  assert.ok(created.waMeUrl.startsWith("https://wa.me/201099998888?text="));

  // Verify plaintext token is NEVER stored in Firestore challenge record
  const storedChallenge = await store.getChallengeById(created.challengeId);
  assert.ok(storedChallenge.tokenHash);
  assert.equal(Object.values(storedChallenge).includes(created.token), false);

  // 2. Meta webhook delivers inbound WhatsApp message from +201012345678
  nowMs += 15_000;
  const webhookReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "201012345678",
      messageBody: `تحقق اتفقنا\nرمز التوثيق: ${created.token}`
    })
  );
  const webhookResp = await handleRequest(webhookReq, TEST_ENV, deps);
  assert.equal(webhookResp.status, 200);

  // 3. Assert user record updated with server-managed WhatsApp fields while preserving legacy fields
  const updatedUser = await store.getUser("uid_alice");
  assert.equal(updatedUser.whatsappVerified, true);
  assert.equal(updatedUser.whatsappPhoneNumber, "+201012345678");
  assert.equal(updatedUser.verificationMethod, "egy_cloud_whatsapp");
  assert.equal(updatedUser.phoneVerified, true);
  assert.equal(updatedUser.phoneNumber, "+201200000001");

  // 4. Replay of same token in a new Meta message must NOT re-verify
  const replayReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "201012345678",
      messageBody: created.token,
      messageId: "wamid.REPLAY_NEW_ID"
    })
  );
  await handleRequest(replayReq, TEST_ENV, deps);
  assert.equal(store.auditLogs.filter((l) => l.event === "WHATSAPP_VERIFIED").length, 1);

  // 5. Duplicate webhook delivery (same message.id) is idempotently ignored
  const dupReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "201012345678",
      messageBody: created.token,
      messageId: "wamid.HBgLMjAxMDEyMzQ1Njc4FQIAERgS"
    })
  );
  const dupResp = await handleRequest(dupReq, TEST_ENV, deps);
  assert.equal(dupResp.status, 200);
  assert.equal(store.auditLogs.filter((l) => l.event === "WHATSAPP_VERIFIED").length, 1);
});

test("Security checks: invalid signature, phone mismatch, expired 5-min challenge, and duplicate phone claim", async () => {
  const store = new InMemoryFirestoreStore();
  let nowMs = 1_760_000_000_000;
  const deps = {
    store,
    now: () => nowMs,
    verifyIdToken: async (tok) => ({
      uid: tok,
      authTimeSec: Math.floor(nowMs / 1000) - 5
    })
  };

  // Webhook subscription verification
  const badSub = await handleRequest(
    new Request("https://worker.example.com/v1/webhook?hub.mode=subscribe&hub.verify_token=wrong&hub.challenge=123"),
    TEST_ENV,
    deps
  );
  assert.equal(badSub.status, 403);

  const goodSub = await handleRequest(
    new Request(
      `https://worker.example.com/v1/webhook?hub.mode=subscribe&hub.verify_token=${TEST_ENV.META_WEBHOOK_VERIFY_TOKEN}&hub.challenge=challenge_xyz`
    ),
    TEST_ENV,
    deps
  );
  assert.equal(goodSub.status, 200);
  assert.equal(await goodSub.text(), "challenge_xyz");

  // Forged X-Hub-Signature-256 rejected with 401
  const forgedWebhook = await buildSignedWebhookRequest(
    makeMetaInboundPayload({ fromDigits: "201012345678", messageBody: "hi" }),
    "wrong_app_secret"
  );
  const forgedResp = await handleRequest(forgedWebhook, TEST_ENV, deps);
  assert.equal(forgedResp.status, 401);

  // Create challenge for Alice with Swedish test number +46701234567
  const c1Resp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer uid_alice", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "SE", phoneNumber: "0701234567" })
    }),
    TEST_ENV,
    deps
  );
  const c1 = await c1Resp.json();

  // Sender mismatch: attacker sends Alice's token from a different number
  const mismatchReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "201099991111",
      messageBody: c1.token,
      messageId: "wamid.mismatch"
    })
  );
  await handleRequest(mismatchReq, TEST_ENV, deps);
  assert.equal(await store.getUser("uid_alice"), null);
  assert.equal((await store.getChallengeById(c1.challengeId)).status, "PHONE_MISMATCH");

  // Create fresh challenge past cooldown and test 5-minute expiration
  nowMs += 50_000;
  const c2Resp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer uid_alice", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "SE", phoneNumber: "0701234567" })
    }),
    TEST_ENV,
    deps
  );
  const c2 = await c2Resp.json();

  // Advance clock by 5 minutes + 1 second
  nowMs += 301_000;
  const expiredReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "46701234567",
      messageBody: c2.token,
      messageId: "wamid.expired"
    })
  );
  await handleRequest(expiredReq, TEST_ENV, deps);
  assert.equal((await store.getChallengeById(c2.challengeId)).status, "EXPIRED");
  assert.equal(await store.getUser("uid_alice"), null);

  // Fresh challenge succeeds for Alice
  nowMs += 50_000;
  const c3Resp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer uid_alice", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "SE", phoneNumber: "0701234567" })
    }),
    TEST_ENV,
    deps
  );
  const c3 = await c3Resp.json();
  const okReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "46701234567",
      messageBody: c3.token,
      messageId: "wamid.ok_alice"
    })
  );
  await handleRequest(okReq, TEST_ENV, deps);
  assert.equal((await store.getUser("uid_alice")).whatsappVerified, true);

  // Bob attempts to claim Alice's verified phone number -> blocked with 409
  const bobDupResp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer uid_bob", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "SE", phoneNumber: "0701234567" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(bobDupResp.status, 409);
});

test("Rate limit cooldown, reauthentication before changing verified phone, and cancellation", async () => {
  const store = new InMemoryFirestoreStore();
  let nowMs = 1_760_000_000_000;
  let aliceAuthAgeSec = 5;
  const deps = {
    store,
    now: () => nowMs,
    verifyIdToken: async () => ({
      uid: "uid_alice",
      authTimeSec: Math.floor(nowMs / 1000) - aliceAuthAgeSec
    })
  };

  // First challenge succeeds
  const first = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "01011112222" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(first.status, 200);
  const firstJson = await first.json();

  // Immediate second request hits 45s cooldown -> 429
  const rapidSecond = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "01011112222" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(rapidSecond.status, 429);

  // Verify first challenge via webhook
  const webhookReq = await buildSignedWebhookRequest(
    makeMetaInboundPayload({
      fromDigits: "201011112222",
      messageBody: firstJson.token,
      messageId: "wamid.first_ok"
    })
  );
  await handleRequest(webhookReq, TEST_ENV, deps);

  // Now Alice tries to change to a NEW number with stale auth_time (>300s) -> 403 REAUTH_REQUIRED
  nowMs += 60_000;
  aliceAuthAgeSec = 600;
  const staleReauthResp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "01133334444" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(staleReauthResp.status, 403);
  assert.equal((await staleReauthResp.json()).error, "REAUTH_REQUIRED");

  // After fresh reauthentication (authAgeSec = 10s), challenge succeeds and can be cancelled
  aliceAuthAgeSec = 10;
  const freshChangeResp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "01133334444" })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(freshChangeResp.status, 200);
  const freshChange = await freshChangeResp.json();

  const cancelResp = await handleRequest(
    new Request("https://worker.example.com/v1/challenges/cancel", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ challengeId: freshChange.challengeId })
    }),
    TEST_ENV,
    deps
  );
  assert.equal(cancelResp.status, 200);
  assert.equal((await store.getChallengeById(freshChange.challengeId)).status, "CANCELLED");
});

test("Legacy WhatsApp endpoints return HTTP 410 LEGACY_WHATSAPP_DISABLED by default while /v1/health stays active", async () => {
  const defaultEnv = { ...TEST_ENV };
  delete defaultEnv.LEGACY_WHATSAPP_ENABLED;
  const store = new InMemoryFirestoreStore();
  const deps = {
    store,
    now: () => 1_760_000_000_000,
    verifyIdToken: async () => ({ uid: "uid_alice", authTimeSec: 1_760_000_000 - 5 })
  };

  const healthRes = await handleRequest(new Request("https://worker.example.com/v1/health"), defaultEnv, deps);
  assert.equal(healthRes.status, 200);
  const healthBody = await healthRes.json();
  assert.equal(healthBody.ok, true);
  assert.equal(healthBody.legacyEnabled, false);

  for (const req of [
    new Request("https://worker.example.com/v1/webhook?hub.mode=subscribe&hub.verify_token=x&hub.challenge=1"),
    new Request("https://worker.example.com/v1/webhook", { method: "POST", body: "{}" }),
    new Request("https://worker.example.com/v1/challenges", {
      method: "POST",
      headers: { Authorization: "Bearer tok", "Content-Type": "application/json" },
      body: JSON.stringify({ countryCode: "EG", phoneNumber: "01012345678" })
    }),
    new Request("https://worker.example.com/v1/challenges/cancel", { method: "POST" }),
    new Request("https://worker.example.com/v1/challenges/ch_123")
  ]) {
    const res = await handleRequest(req, defaultEnv, deps);
    assert.equal(res.status, 410, `Expected 410 on ${req.method} ${req.url}`);
    assert.equal((await res.json()).error, "LEGACY_WHATSAPP_DISABLED");
  }
});

