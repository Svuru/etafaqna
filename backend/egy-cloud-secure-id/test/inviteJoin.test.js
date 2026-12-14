import test from "node:test";
import assert from "node:assert/strict";
import { createSecureIdHandler } from "../src/handler.js";
import { createMemorySecureIdBackendStore, createFirestoreRestStore } from "../src/firestoreStore.js";

const code = "ABCDEFGHJKLMNPQRSTUVWXYZ";
const validContract = { creatorId: "alice", inviteCode: code, memberUids: ["alice"], status: "DRAFT" };
const validInvite = { contractId: "contract-1", creatorId: "alice", status: "OPEN", inviteChannel: "LINK" };
const env = { FIREBASE_PROJECT_ID: "test-staging" };

function makeHandler({ invite = validInvite, contract = validContract, verifyToken } = {}) {
  const store = createMemorySecureIdBackendStore({
    contractsSeed: { "contract-1": structuredClone(contract) },
    invitesSeed: { [code]: structuredClone(invite) }
  });
  const handler = createSecureIdHandler({
    store,
    verifyToken: verifyToken || (async (token) => {
      if (!token.startsWith("uid:")) throw new Error("INVALID");
      return { uid: token.slice(4), email: "", name: "" };
    })
  });
  return { store, handler };
}

function request(uid, inviteCode = code, extra = {}) {
  return new Request("https://staging.example/v1/contracts/join", {
    method: "POST",
    headers: { "Authorization": `Bearer uid:${uid}`, "Content-Type": "application/json" },
    body: JSON.stringify({ inviteCode, ...extra })
  });
}

test("browser invite fallback provides generic instructions without exposing the code", async () => {
  const { handler } = makeHandler();
  const res = await handler(new Request(`https://staging.example/join?code=${code}`), env);
  assert.equal(res.status, 200);
  assert.match(res.headers.get("content-type"), /^text\/html/);
  assert.equal(res.headers.get("cache-control"), "no-store");
  assert.equal(res.headers.get("referrer-policy"), "no-referrer");
  assert.match(res.headers.get("content-security-policy"), /default-src 'none'/);
  const body = await res.text();
  assert.match(body, /دعوة اتفاقنا/);
  assert.ok(!body.includes(code));
});

test("join uses the invite, closes it atomically, and supports a same-member retry", async () => {
  const { handler, store } = makeHandler();
  const first = await handler(request("bob"), env);
  assert.equal(first.status, 200);
  assert.deepEqual(await first.json(), { contractId: "contract-1", alreadyMember: false });
  assert.deepEqual((await store.getContract("contract-1")).memberUids, ["alice", "bob"]);
  assert.equal(store.getInviteForTest(code).status, "CLOSED");
  const retry = await handler(request("bob"), env);
  assert.equal(retry.status, 200);
  assert.deepEqual(await retry.json(), { contractId: "contract-1", alreadyMember: true });
  const outsider = await handler(request("carol"), env);
  assert.equal(outsider.status, 404);
  assert.deepEqual((await store.getContract("contract-1")).memberUids, ["alice", "bob"]);
});

test("unbound, forged, closed or otherwise invalid invitations never add a member", async () => {
  const cases = [
    { invite: { ...validInvite, creatorId: "mallory" } },
    { contract: { ...validContract, inviteCode: "OTHER123" } },
    { invite: { ...validInvite, status: "CLOSED" } },
    { contract: { ...validContract, status: "COMPLETED" } },
    { contract: { ...validContract, memberUids: ["alice", "someone"] } },
    { invite: { ...validInvite, contractId: "../users/alice" } }
  ];
  for (const testCase of cases) {
    const { handler, store } = makeHandler(testCase);
    const res = await handler(request("bob", code, { contractId: "contract-1", memberUids: ["bob"] }), env);
    assert.equal(res.status, 404);
    assert.equal((await res.json()).error, "INVITE_INVALID_OR_UNAVAILABLE");
    assert.ok(!(await store.getContract("contract-1")).memberUids.includes("bob"));
  }
});

test("two claimants racing for the same link produce exactly one new member", async () => {
  const { handler, store } = makeHandler();
  const [bob, carol] = await Promise.all([
    handler(request("bob"), env), handler(request("carol"), env)
  ]);
  assert.deepEqual([bob.status, carol.status].sort(), [200, 404]);
  const members = (await store.getContract("contract-1")).memberUids;
  assert.equal(members.length, 2);
  assert.equal(members.filter((uid) => uid === "bob" || uid === "carol").length, 1);
});

test("recipient-bound invitations require the matching verified identity", async () => {
  const cases = [
    { inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: { email: "PERSON@example.com", emailVerified: true }, accepted: true },
    { inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: { email: "person@example.com", emailVerified: false }, accepted: false },
    { inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: { email: "other@example.com", emailVerified: true }, accepted: false },
    { inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: {}, accepted: false },
    { inviteChannel: "PHONE", invitedContact: "+46701234567", claims: { phoneNumber: "+46701234567" }, accepted: true },
    { inviteChannel: "PHONE", invitedContact: "+46701234567", claims: { phoneNumber: "+46707654321" }, accepted: false },
    { inviteChannel: "PHONE", invitedContact: "+46701234567", claims: {}, accepted: false },
    { inviteChannel: "PHONE", invitedContact: "0701234567", claims: { phoneNumber: "+46701234567" }, accepted: false },
    { inviteChannel: "LINK", invitedContact: "person@example.com", claims: {}, accepted: false }
  ];
  for (const { inviteChannel, invitedContact, claims, accepted } of cases) {
    const { handler, store } = makeHandler({
      invite: { ...validInvite, inviteChannel, invitedContact },
      contract: { ...validContract, invitedPartyContact: invitedContact },
      verifyToken: async () => ({ uid: "bob", ...claims })
    });
    const res = await handler(request("bob"), env);
    assert.equal(res.status, accepted ? 200 : 404, `${inviteChannel} ${JSON.stringify(claims)}`);
    assert.equal((await store.getContract("contract-1")).memberUids.includes("bob"), accepted);
    assert.equal(store.getInviteForTest(code).status, accepted ? "CLOSED" : "OPEN");
  }
});

test("the invitation cannot downgrade or change the agreement's specified recipient", async () => {
  const cases = [
    { target: "person@example.com", inviteChannel: "LINK", invitedContact: "", claims: {}, accepted: false },
    { target: "+46701234567", inviteChannel: "LINK", invitedContact: "", claims: {}, accepted: false },
    { target: "person@example.com", inviteChannel: "EMAIL", invitedContact: "other@example.com", claims: { email: "other@example.com", emailVerified: true }, accepted: false },
    { target: "+46701234567", inviteChannel: "PHONE", invitedContact: "+46707654321", claims: { phoneNumber: "+46707654321" }, accepted: false },
    { target: "", inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: { email: "person@example.com", emailVerified: true }, accepted: false },
    { target: "PERSON@example.com", inviteChannel: "EMAIL", invitedContact: "person@example.com", claims: { email: "person@example.com", emailVerified: true }, accepted: true },
    { target: "+46701234567", inviteChannel: "PHONE", invitedContact: "+46701234567", claims: { phoneNumber: "+46701234567" }, accepted: true },
    { target: "", inviteChannel: "LINK", invitedContact: "", claims: {}, accepted: true }
  ];
  for (const { target, inviteChannel, invitedContact, claims, accepted } of cases) {
    const { handler, store } = makeHandler({
      contract: { ...validContract, invitedPartyContact: target },
      invite: { ...validInvite, inviteChannel, invitedContact },
      verifyToken: async () => ({ uid: "bob", ...claims })
    });
    const res = await handler(request("bob"), env);
    assert.equal(res.status, accepted ? 200 : 404, `${target} -> ${inviteChannel} ${invitedContact}`);
    assert.equal((await store.getContract("contract-1")).memberUids.includes("bob"), accepted);
    assert.equal(store.getInviteForTest(code).status, accepted ? "CLOSED" : "OPEN");
  }
});

test("join rejects unauthenticated requests and limits repeated guesses per user", async () => {
  const { handler } = makeHandler();
  const unauth = await handler(new Request("https://staging.example/v1/contracts/join", { method: "POST" }), env);
  assert.equal(unauth.status, 401);
  for (let i = 0; i < 12; i++) {
    assert.equal((await handler(request("mallory", `BAD00${i}`), env)).status, 404);
  }
  assert.equal((await handler(request("mallory"), env)).status, 429);
  assert.equal((await handler(request("bob"), env)).status, 200);
});

test("join rejects legacy short codes and rate-limits a Cloudflare IP across users", async () => {
  const { handler } = makeHandler();
  const short = await handler(request("bob", "ABCDEFGH"), env);
  assert.equal(short.status, 404);
  const ipRequest = (uid, inviteCode = code) => new Request("https://staging.example/v1/contracts/join", {
    method: "POST",
    headers: {
      "Authorization": `Bearer uid:${uid}`,
      "Content-Type": "application/json",
      "CF-Connecting-IP": "192.0.2.1"
    },
    body: JSON.stringify({ inviteCode })
  });
  assert.equal((await handler(ipRequest("missing-secret"), env)).status, 503);
  const protectedEnv = { ...env, RECOVERY_PEPPER: "test-pepper-not-production" };
  for (let i = 0; i < 60; i++) {
    assert.equal((await handler(ipRequest(`test-user-${i}`, "BAD"), protectedEnv)).status, 404);
  }
  assert.equal((await handler(ipRequest("new-user"), protectedEnv)).status, 429);
});

test("REST join commits contract membership and invite closure in one transaction", async () => {
  const root = "projects/test/databases/(default)/documents";
  const commits = [];
  const fields = (data) => Object.fromEntries(Object.entries(data).map(([k, v]) => [k,
    Array.isArray(v) ? { arrayValue: { values: v.map((x) => ({ stringValue: x })) } } : { stringValue: v }
  ]));
  const fetchImpl = async (url, init) => {
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: "tx-1" });
    if (url.endsWith(":batchGet")) {
      const body = JSON.parse(init.body);
      assert.equal(body.transaction, "tx-1");
      return Response.json(body.documents.map((name) => ({ found: {
        name, fields: fields(name.endsWith(`/invites/${code}`) ? validInvite : validContract)
      } })));
    }
    if (url.endsWith(":commit")) {
      commits.push(JSON.parse(init.body));
      return Response.json({ writeResults: [{}, {}] });
    }
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({
    projectId: "test", databaseId: "(default)", useEmulatorNoAuth: true,
    apiOrigin: "http://localhost:8085", fetchImpl
  });
  assert.deepEqual(await store.joinContractByInvite({ inviteCode: code, uid: "bob", nowMs: 1000 }),
    { contractId: "contract-1", alreadyMember: false });
  assert.equal(commits.length, 1);
  assert.equal(commits[0].transaction, "tx-1");
  assert.equal(commits[0].writes.length, 2);
  assert.equal(commits[0].writes[0].update.name, `${root}/contracts/contract-1`);
  assert.equal(commits[0].writes[1].update.name, `${root}/invites/${code}`);
  assert.equal(commits[0].writes[1].update.fields.status.stringValue, "CLOSED");
});

test("an invite read conflict returns a retryable conflict and never commits membership", async () => {
  const calls = [];
  const store = createFirestoreRestStore({
    projectId: "test", databaseId: "(default)", useEmulatorNoAuth: true,
    apiOrigin: "http://localhost:8085",
    fetchImpl: async (url) => {
      const method = url.split(":").at(-1);
      calls.push(method);
      if (method === "beginTransaction") return Response.json({ transaction: "join-tx" });
      if (method === "batchGet") return Response.json({ error: "ABORTED" }, { status: 409 });
      if (method === "rollback") return Response.json({});
      throw new Error("Unexpected Firestore request");
    }
  });
  store.checkAndIncrementRateLimit = async () => ({ allowed: true });
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "bob" }) });
  const res = await handler(request("bob"), env);
  assert.equal(res.status, 409);
  assert.deepEqual(await res.json(), { error: "CONCURRENT_MODIFICATION_CONFLICT", retryable: true });
  assert.deepEqual(calls, ["beginTransaction", "batchGet", "rollback"]);
});

test("unknown commit outcome remains uncertain rather than retrying the join", async () => {
  const { handler, store } = makeHandler();
  store.joinContractByInvite = async () => { throw new Error("FIRESTORE_TX_COMMIT_UNCERTAIN:test"); };
  const res = await handler(request("bob"), env);
  assert.equal(res.status, 504);
  assert.equal((await res.json()).error, "COMMIT_OUTCOME_UNCERTAIN");
});

test("join stays below the free-tier subrequest limit even with repeated transaction conflicts", async () => {
  let fetchCount = 0;
  let transactionCounter = 0;
  const commitsByDocument = new Map();
  const fieldMap = (data) => Object.fromEntries(Object.entries(data).map(([k, v]) => [k,
    Array.isArray(v) ? { arrayValue: { values: v.map((x) => ({ stringValue: x })) } } : { stringValue: v }
  ]));
  const root = "projects/test/databases/(default)/documents";
  const fetchImpl = async (url, init) => {
    fetchCount++;
    if (url.endsWith(":beginTransaction")) return Response.json({ transaction: `tx-${++transactionCounter}` });
    if (url.endsWith(":batchGet")) {
      const { documents } = JSON.parse(init.body);
      return Response.json(documents.map((name) => {
        if (name.includes("/secureIdRateLimits/")) return { missing: name };
        return { found: { name, fields: fieldMap(name.endsWith(`/invites/${code}`) ? validInvite : validContract) } };
      }));
    }
    if (url.endsWith(":commit")) {
      const body = JSON.parse(init.body);
      const firstDoc = body.writes[0].update.name;
      const seen = (commitsByDocument.get(firstDoc) || 0) + 1;
      commitsByDocument.set(firstDoc, seen);
      const failures = firstDoc.includes("/secureIdRateLimits/") ? 2 : 5;
      return seen <= failures ? Response.json({ error: "ABORTED" }, { status: 409 }) : Response.json({});
    }
    if (url.endsWith(":rollback")) return Response.json({});
    throw new Error(`Unexpected mock URL: ${url}`);
  };
  const store = createFirestoreRestStore({
    projectId: "test", databaseId: "(default)", useEmulatorNoAuth: true,
    apiOrigin: "http://localhost:8085", fetchImpl
  });
  const handler = createSecureIdHandler({ store, verifyToken: async () => ({ uid: "bob" }) });
  const req = new Request("https://staging.example/v1/contracts/join", {
    method: "POST",
    headers: {
      "Authorization": "Bearer token", "Content-Type": "application/json",
      "CF-Connecting-IP": "192.0.2.1"
    },
    body: JSON.stringify({ inviteCode: code })
  });
  const res = await handler(req, { ...env, RECOVERY_PEPPER: "test-pepper" });
  assert.equal(res.status, 200);
  assert.equal(fetchCount, 42);
  // The fake verifier and emulator store do not fetch JWKS or OAuth. Reserve
  // three additional cold-cache requests (two JWKS plus one OAuth exchange).
  assert.ok(fetchCount + 3 < 50);
  assert.ok([...commitsByDocument.keys()].some((p) => p === `${root}/contracts/contract-1`));
});
