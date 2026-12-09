// Firebase ID Token verifier using Google's official JWKS certs & Web Crypto RSASSA-PKCS1-v1_5.

const FIREBASE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

let cachedJwks = null;
let cachedJwksExpiresAtMs = 0;

function base64UrlToUint8Array(input) {
  const normalized = input.replace(/-/g, "+").replace(/_/g, "/");
  const pad = normalized.length % 4 === 0 ? "" : "=".repeat(4 - (normalized.length % 4));
  const binary = atob(normalized + pad);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function decodeJsonBase64Url(segment) {
  const bytes = base64UrlToUint8Array(segment);
  return JSON.parse(new TextDecoder().decode(bytes));
}

async function fetchJwks(fetchImpl = fetch, nowMs = Date.now()) {
  if (cachedJwks && nowMs < cachedJwksExpiresAtMs) {
    return cachedJwks;
  }
  const resp = await fetchImpl(FIREBASE_JWKS_URL, { method: "GET" });
  if (!resp.ok) {
    throw new Error(`Failed to fetch Firebase JWKS (${resp.status})`);
  }
  const cacheControl = resp.headers.get("cache-control") || "";
  const maxAgeMatch = cacheControl.match(/max-age=(\d+)/i);
  const ttlSec = maxAgeMatch ? Math.min(Math.max(parseInt(maxAgeMatch[1], 10), 60), 3600) : 300;
  const data = await resp.json();
  if (!data || !Array.isArray(data.keys)) {
    throw new Error("Invalid JWKS payload from Google");
  }
  cachedJwks = data.keys;
  cachedJwksExpiresAtMs = nowMs + ttlSec * 1000;
  return cachedJwks;
}

export async function verifyFirebaseIdToken(
  idToken,
  { projectId, nowMs = Date.now(), fetchImpl = fetch, jwksOverride = null }
) {
  if (!idToken || typeof idToken !== "string") {
    throw new Error("Missing Firebase ID token");
  }
  const parts = idToken.trim().split(".");
  if (parts.length !== 3) {
    throw new Error("Malformed JWT");
  }
  const [headerSeg, payloadSeg, sigSeg] = parts;
  const header = decodeJsonBase64Url(headerSeg);
  const payload = decodeJsonBase64Url(payloadSeg);

  if (header.alg !== "RS256" || !header.kid) {
    throw new Error("Unsupported JWT algorithm or missing kid");
  }

  const nowSec = Math.floor(nowMs / 1000);
  const expectedIssuer = `https://securetoken.google.com/${projectId}`;
  if (payload.aud !== projectId) {
    throw new Error("Invalid token audience");
  }
  if (payload.iss !== expectedIssuer) {
    throw new Error("Invalid token issuer");
  }
  if (typeof payload.sub !== "string" || !payload.sub || payload.sub.length > 128) {
    throw new Error("Invalid token subject");
  }
  if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
    throw new Error("Firebase ID token expired");
  }
  if (typeof payload.iat !== "number" || payload.iat > nowSec + 60) {
    throw new Error("Firebase ID token issued in the future");
  }

  const keys = jwksOverride || (await fetchJwks(fetchImpl, nowMs));
  const jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) {
    throw new Error("Matching signing key not found");
  }

  const cryptoKey = await globalThis.crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const signingInput = new TextEncoder().encode(`${headerSeg}.${payloadSeg}`);
  const signatureBytes = base64UrlToUint8Array(sigSeg);
  const verified = await globalThis.crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    signatureBytes,
    signingInput
  );
  if (!verified) {
    throw new Error("Invalid Firebase ID token signature");
  }

  return {
    uid: payload.sub,
    email: typeof payload.email === "string" ? payload.email : null,
    authTimeSec: typeof payload.auth_time === "number" ? payload.auth_time : payload.iat,
    signInProvider: payload.firebase?.sign_in_provider || null
  };
}

export function resetJwksCacheForTests() {
  cachedJwks = null;
  cachedJwksExpiresAtMs = 0;
}
