// Cryptographic primitives using Web Crypto API (Cloudflare Workers & Node 20+ compatible).

const TOKEN_PREFIX = "EGY";
const TOKEN_REGEX = /\b(EGY-[A-F0-9]{8}-[A-F0-9]{8}-[A-F0-9]{8}-[A-F0-9]{8})\b/i;

export function bytesToHex(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let out = "";
  for (let i = 0; i < arr.length; i++) {
    out += arr[i].toString(16).padStart(2, "0");
  }
  return out;
}

export function generateChallengeToken() {
  const bytes = new Uint8Array(16); // 128 bits CSPRNG entropy
  globalThis.crypto.getRandomValues(bytes);
  const hex = bytesToHex(bytes).toUpperCase();
  return `${TOKEN_PREFIX}-${hex.slice(0, 8)}-${hex.slice(8, 16)}-${hex.slice(16, 24)}-${hex.slice(24, 32)}`;
}

export function generateId(prefix = "id") {
  const bytes = new Uint8Array(12);
  globalThis.crypto.getRandomValues(bytes);
  return `${prefix}_${bytesToHex(bytes)}`;
}

export async function sha256Hex(input) {
  const encoded = new TextEncoder().encode(input);
  const digest = await globalThis.crypto.subtle.digest("SHA-256", encoded);
  return bytesToHex(digest);
}

export async function hashToken(token) {
  return sha256Hex(`egy_token_v1:${String(token || "").trim().toUpperCase()}`);
}

export async function hashPhone(e164Phone, pepper = "") {
  return sha256Hex(`egy_phone_v1:${pepper}:${String(e164Phone || "").trim()}`);
}

export async function hmacSha256Hex(secret, rawBodyBytes) {
  const key = await globalThis.crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await globalThis.crypto.subtle.sign("HMAC", key, rawBodyBytes);
  return bytesToHex(sig);
}

export function timingSafeEqualAscii(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const enc = new TextEncoder();
  const ab = enc.encode(a);
  const bb = enc.encode(b);
  const maxLen = Math.max(ab.length, bb.length);
  let diff = ab.length ^ bb.length;
  for (let i = 0; i < maxLen; i++) {
    const x = i < ab.length ? ab[i] : 0;
    const y = i < bb.length ? bb[i] : 0;
    diff |= x ^ y;
  }
  return diff === 0;
}

export async function verifyMetaHubSignature(signatureHeader, rawBodyBytes, appSecret) {
  if (!signatureHeader || !appSecret) return false;
  const trimmed = String(signatureHeader).trim();
  if (!trimmed.toLowerCase().startsWith("sha256=")) return false;
  const providedHex = trimmed.slice(7).toLowerCase();
  if (!/^[a-f0-9]{64}$/.test(providedHex)) return false;
  const expectedHex = await hmacSha256Hex(appSecret, rawBodyBytes);
  return timingSafeEqualAscii(providedHex, expectedHex.toLowerCase());
}

export function extractVerificationToken(messageBody) {
  if (typeof messageBody !== "string") return null;
  const match = messageBody.match(TOKEN_REGEX);
  return match ? match[1].toUpperCase() : null;
}
