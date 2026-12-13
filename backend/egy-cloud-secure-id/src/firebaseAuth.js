import { fromBase64Url } from "./crypto.js";

const JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
let cachedKeys = null;
let cachedAtMs = 0;

export function resetFirebaseJwksCacheForTests() {
  cachedKeys = null;
  cachedAtMs = 0;
}

async function fetchWithTimeout(fetchImpl, url, init = {}, timeoutMs = 3000) {
  if (!timeoutMs || timeoutMs <= 0 || typeof AbortController === "undefined") {
    return fetchImpl(url, init);
  }
  const controller = new AbortController();
  const timer = setTimeout(() => {
    controller.abort(new Error(`JWKS_FETCH_TIMEOUT_${timeoutMs}MS`));
  }, timeoutMs);
  try {
    return await fetchImpl(url, { ...init, signal: controller.signal });
  } catch (err) {
    if (err?.name === "AbortError" || /JWKS_FETCH_TIMEOUT|aborted/i.test(String(err?.message || err))) {
      throw new Error(`JWKS_FETCH_TIMEOUT:${timeoutMs}`);
    }
    throw err;
  } finally {
    clearTimeout(timer);
  }
}

async function getGoogleJwks(fetchImpl = fetch, forceRefresh = false, timeoutMs = 3000) {
  const now = Date.now();
  if (!forceRefresh && cachedKeys && now - cachedAtMs < 3600_000) {
    return cachedKeys;
  }
  const res = await fetchWithTimeout(fetchImpl, JWKS_URL, { method: "GET" }, timeoutMs);
  if (!res.ok) throw new Error(`JWKS_FETCH_FAILED:${res.status}`);
  const data = await res.json();
  cachedKeys = data.keys || [];
  cachedAtMs = now;
  return cachedKeys;
}

export async function verifyFirebaseIdToken(
  idToken,
  projectId,
  fetchImpl = fetch,
  { jwksTimeoutMs = 3000 } = {}
) {
  if (!projectId || typeof projectId !== "string" || !projectId.trim()) {
    throw new Error("SERVER_MISCONFIGURED_FIREBASE_PROJECT_ID");
  }
  const normalizedProjectId = projectId.trim();

  if (!idToken || typeof idToken !== "string") {
    throw new Error("MISSING_ID_TOKEN");
  }
  const parts = idToken.split(".");
  if (parts.length !== 3) {
    throw new Error("MALFORMED_JWT");
  }
  const [headerB64, payloadB64, sigB64] = parts;
  const header = JSON.parse(new TextDecoder().decode(fromBase64Url(headerB64)));
  const payload = JSON.parse(new TextDecoder().decode(fromBase64Url(payloadB64)));

  if (header.alg !== "RS256" || !header.kid) {
    throw new Error("UNSUPPORTED_JWT_ALG");
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (!payload.sub || typeof payload.sub !== "string") throw new Error("JWT_MISSING_SUB");
  if (typeof payload.exp !== "number" || payload.exp <= nowSec) throw new Error("JWT_EXPIRED");
  if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) throw new Error("JWT_FUTURE_IAT");
  if (payload.auth_time !== undefined && (typeof payload.auth_time !== "number" || payload.auth_time > nowSec + 300)) {
    throw new Error("JWT_INVALID_AUTH_TIME");
  }
  if (payload.aud !== normalizedProjectId) throw new Error("JWT_AUD_MISMATCH");
  if (payload.iss !== `https://securetoken.google.com/${normalizedProjectId}`) {
    throw new Error("JWT_ISS_MISMATCH");
  }

  let keys = await getGoogleJwks(fetchImpl, false, jwksTimeoutMs);
  let jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) {
    // Handle key rotation if cache might be stale
    keys = await getGoogleJwks(fetchImpl, true, jwksTimeoutMs);
    jwk = keys.find((k) => k.kid === header.kid);
  }
  if (!jwk) throw new Error("JWKS_KID_NOT_FOUND");

  const key = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const signingInput = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const sigBytes = fromBase64Url(sigB64);
  const ok = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, sigBytes, signingInput);
  if (!ok) throw new Error("JWT_INVALID_SIGNATURE");

  return {
    uid: payload.sub,
    email: payload.email || "",
    emailVerified: payload.email_verified === true,
    phoneNumber: typeof payload.phone_number === "string" ? payload.phone_number : "",
    name: payload.name || "",
    authTimeSec: payload.auth_time || 0
  };
}
