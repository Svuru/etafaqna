export function toBase64Url(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let binary = "";
  for (let i = 0; i < arr.length; i++) {
    binary += String.fromCharCode(arr[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function fromBase64Url(str) {
  if (typeof str !== "string" || str.length === 0) {
    throw new Error("INVALID_BASE64URL");
  }
  const normalized = str.replace(/-/g, "+").replace(/_/g, "/");
  const pad = normalized.length % 4 === 0 ? "" : "=".repeat(4 - (normalized.length % 4));
  const binary = atob(normalized + pad);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

export function toHex(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  return Array.from(arr)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export function fromHex(hex) {
  if (typeof hex !== "string" || hex.length % 2 !== 0) {
    throw new Error("INVALID_HEX");
  }
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export async function sha256Bytes(data) {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return new Uint8Array(digest);
}

export async function sha256Hex(data) {
  const bytes = await sha256Bytes(data);
  return toHex(bytes);
}

export function randomChallengeBase64Url(numBytes = 32) {
  const bytes = new Uint8Array(numBytes);
  crypto.getRandomValues(bytes);
  return toBase64Url(bytes);
}

export function constantTimeEqualBytes(a, b) {
  if (!(a instanceof Uint8Array) || !(b instanceof Uint8Array) || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

export function constantTimeEqualStr(a, b) {
  const enc = new TextEncoder();
  return constantTimeEqualBytes(enc.encode(String(a || "")), enc.encode(String(b || "")));
}

// =========================================================================
// Authoritative Canonical Agreement Snapshot Hash v3 (Byte-for-Byte Parity
// with Android AgreementIntegrityEngine.computeCanonicalSnapshotHash)
// =========================================================================

function nfcTrim(value) {
  return String(value ?? "").trim().normalize("NFC");
}

function lengthPrefixedUtf8(value) {
  const str = String(value ?? "");
  const bytes = new TextEncoder().encode(str);
  return `${bytes.length}:${str}`;
}

export async function computeCanonicalSnapshotHashV3({
  contractType = "GENERAL",
  title = "",
  terms = "",
  amount = null,
  currency = "جنيه",
  dueDate = null,
  version = 1,
  attachmentHashes = []
}) {
  const hasAmount = amount !== null && amount !== undefined && amount !== "" && Number.isFinite(Number(amount));
  const normalizedAmount = hasAmount ? Number(amount).toFixed(2) : "";
  const sortedAttachments = (Array.isArray(attachmentHashes) ? attachmentHashes : [])
    .map((h) => nfcTrim(h).toLowerCase())
    .filter((h) => h.length > 0)
    .sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))
    .join(",");

  const fields = [
    "v3-nfc-lp",
    nfcTrim(contractType),
    nfcTrim(title),
    nfcTrim(terms),
    normalizedAmount,
    nfcTrim(currency),
    nfcTrim(dueDate ?? ""),
    String(Math.max(1, Number(version || 1))),
    sortedAttachments
  ];
  const canonicalPayload = fields.map(lengthPrefixedUtf8).join("|");
  return sha256Hex(canonicalPayload);
}

export async function generateAuthenticityRefCode(contractId, snapshotHash) {
  const seed = `EC-REF|${nfcTrim(contractId)}|${String(snapshotHash || "").slice(0, 24)}`;
  const hex = (await sha256Hex(seed)).toUpperCase();
  return `EC-${hex.slice(0, 4)}-${hex.slice(4, 8)}-${hex.slice(8, 12)}`;
}

// =========================================================================
// AES-256-GCM Server-Side Secret Encryption (TOTP)
// =========================================================================

export async function importAesGcmKeyFromBase64(base64OrUrlKey) {
  if (!base64OrUrlKey || typeof base64OrUrlKey !== "string") {
    throw new Error("TOTP_ENCRYPTION_KEY_MISSING");
  }
  const keyBytes = fromBase64Url(base64OrUrlKey.trim());
  if (keyBytes.length !== 32) {
    throw new Error("TOTP_ENCRYPTION_KEY_MUST_BE_32_BYTES");
  }
  return crypto.subtle.importKey("raw", keyBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

export async function aesGcmEncryptString(aesKey, plaintext, aadString = "") {
  const iv = new Uint8Array(12);
  crypto.getRandomValues(iv);
  const data = new TextEncoder().encode(plaintext);
  const additionalData = aadString ? new TextEncoder().encode(aadString) : undefined;
  const encrypted = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, ...(additionalData ? { additionalData } : {}) },
    aesKey,
    data
  );
  return {
    ivB64Url: toBase64Url(iv),
    ciphertextB64Url: toBase64Url(new Uint8Array(encrypted))
  };
}

export async function aesGcmDecryptString(aesKey, ivB64Url, ciphertextB64Url, aadString = "") {
  const iv = fromBase64Url(ivB64Url);
  const ct = fromBase64Url(ciphertextB64Url);
  const additionalData = aadString ? new TextEncoder().encode(aadString) : undefined;
  const decrypted = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv, ...(additionalData ? { additionalData } : {}) },
    aesKey,
    ct
  );
  return new TextDecoder().decode(decrypted);
}

// =========================================================================
// RFC 6238 TOTP & Base32
// =========================================================================

const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

export function generateBase32Secret(numBytes = 20) {
  const bytes = new Uint8Array(numBytes);
  crypto.getRandomValues(bytes);
  let bits = 0;
  let value = 0;
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    value = (value << 8) | bytes[i];
    bits += 8;
    while (bits >= 5) {
      out += BASE32_ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) {
    out += BASE32_ALPHABET[(value << (5 - bits)) & 31];
  }
  return out;
}

export function base32ToBytes(base32) {
  const clean = String(base32 || "").toUpperCase().replace(/[^A-Z2-7]/g, "");
  let bits = 0;
  let value = 0;
  const out = [];
  for (let i = 0; i < clean.length; i++) {
    const idx = BASE32_ALPHABET.indexOf(clean[i]);
    if (idx === -1) throw new Error("INVALID_BASE32");
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
}

export async function computeTotpCodeForStep(secretBase32, timeStep, digits = 6) {
  const secretBytes = base32ToBytes(secretBase32);
  const key = await crypto.subtle.importKey(
    "raw",
    secretBytes,
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"]
  );
  const counterBytes = new Uint8Array(8);
  let counter = BigInt(timeStep);
  for (let i = 7; i >= 0; i--) {
    counterBytes[i] = Number(counter & 0xffn);
    counter >>= 8n;
  }
  const hmac = new Uint8Array(await crypto.subtle.sign("HMAC", key, counterBytes));
  const offset = hmac[hmac.length - 1] & 0x0f;
  const binary =
    ((hmac[offset] & 0x7f) << 24) |
    ((hmac[offset + 1] & 0xff) << 16) |
    ((hmac[offset + 2] & 0xff) << 8) |
    (hmac[offset + 3] & 0xff);
  const otp = binary % 10 ** digits;
  return String(otp).padStart(digits, "0");
}

export async function verifyTotpCode({
  secretBase32,
  code,
  nowMs,
  lastUsedStep = -1,
  periodSeconds = 30,
  skewSteps = 1
}) {
  const normalized = String(code || "").replace(/\s+/g, "");
  if (!/^\d{6}$/.test(normalized)) {
    return { valid: false, reason: "INVALID_FORMAT", matchedStep: null };
  }
  const currentStep = Math.floor(nowMs / 1000 / periodSeconds);
  for (let offset = -skewSteps; offset <= skewSteps; offset++) {
    const candidateStep = currentStep + offset;
    if (candidateStep < 0) continue;
    const expected = await computeTotpCodeForStep(secretBase32, candidateStep, 6);
    if (constantTimeEqualStr(expected, normalized)) {
      if (candidateStep <= Number(lastUsedStep ?? -1)) {
        return { valid: false, reason: "TOTP_STEP_REPLAYED", matchedStep: candidateStep };
      }
      return { valid: true, matchedStep: candidateStep };
    }
  }
  return { valid: false, reason: "TOTP_MISMATCH", matchedStep: null };
}

// =========================================================================
// Recovery Codes: Cloudflare Workers Free <10ms CPU Budget
// Peppered + Per-Code 128-bit CSPRNG Salted HMAC-SHA256 (HKDF-derived key)
// =========================================================================

export function normalizeRecoveryCode(raw) {
  return String(raw || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "");
}

export function generatePlaintextRecoveryCodes(count = 8) {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // unambiguous Crockford-like (80 bits per code)
  const codes = [];
  for (let c = 0; c < count; c++) {
    const rnd = new Uint8Array(12);
    crypto.getRandomValues(rnd);
    let raw = "";
    for (let i = 0; i < 12; i++) {
      raw += alphabet[rnd[i] % alphabet.length];
    }
    codes.push(`${raw.slice(0, 4)}-${raw.slice(4, 8)}-${raw.slice(8, 12)}`);
  }
  return codes;
}

export async function deriveRecoveryPepperKey(env = {}) {
  if (env.RECOVERY_PEPPER && String(env.RECOVERY_PEPPER).trim()) {
    const rawPepper = await sha256Bytes(`egy-cloud-recovery-pepper:${String(env.RECOVERY_PEPPER).trim()}`);
    return crypto.subtle.importKey("raw", rawPepper, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  }
  if (env.TOTP_ENCRYPTION_KEY && String(env.TOTP_ENCRYPTION_KEY).trim()) {
    const rootBytes = fromBase64Url(String(env.TOTP_ENCRYPTION_KEY).trim());
    if (rootBytes.length !== 32) {
      throw new Error("TOTP_ENCRYPTION_KEY_MUST_BE_32_BYTES");
    }
    const hkdfBase = await crypto.subtle.importKey("raw", rootBytes, { name: "HKDF" }, false, ["deriveKey"]);
    return crypto.subtle.deriveKey(
      {
        name: "HKDF",
        hash: "SHA-256",
        salt: new TextEncoder().encode("egy-cloud-secure-id-recovery-v1"),
        info: new TextEncoder().encode("recovery-hmac-pepper")
      },
      hkdfBase,
      { name: "HMAC", hash: "SHA-256", length: 256 },
      false,
      ["sign"]
    );
  }
  throw new Error("RECOVERY_PEPPER_OR_TOTP_KEY_MISSING");
}

export async function hashRecoveryCodeHmac(rawCode, pepperHmacKey, saltHex = null) {
  const clean = normalizeRecoveryCode(rawCode);
  const saltBytes = saltHex ? fromHex(saltHex) : crypto.getRandomValues(new Uint8Array(16));
  const codeBytes = new TextEncoder().encode(`:${clean}`);
  const payload = new Uint8Array(saltBytes.length + codeBytes.length);
  payload.set(saltBytes, 0);
  payload.set(codeBytes, saltBytes.length);
  const sig = await crypto.subtle.sign("HMAC", pepperHmacKey, payload);
  return {
    scheme: "hmac_sha256_pepper_v1",
    saltHex: toHex(saltBytes),
    hashHex: toHex(new Uint8Array(sig))
  };
}

export async function hashRecoveryCodePbkdf2Legacy(rawCode, saltHex) {
  const clean = normalizeRecoveryCode(rawCode);
  const saltBytes = fromHex(saltHex);
  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(clean),
    { name: "PBKDF2" },
    false,
    ["deriveBits"]
  );
  const bits = await crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      hash: "SHA-256",
      salt: saltBytes,
      iterations: 100_000
    },
    keyMaterial,
    256
  );
  return toHex(new Uint8Array(bits));
}

export async function verifyRecoveryCodeEntry(rawCode, entry, pepperHmacKey) {
  if (!entry || !entry.saltHex || !entry.hashHex) return false;
  if (entry.scheme === "hmac_sha256_pepper_v1") {
    const { hashHex } = await hashRecoveryCodeHmac(rawCode, pepperHmacKey, entry.saltHex);
    return constantTimeEqualStr(hashHex, entry.hashHex);
  }
  // Legacy fallback for any older pbkdf2 stored entries
  const legacyHash = await hashRecoveryCodePbkdf2Legacy(rawCode, entry.saltHex);
  return constantTimeEqualStr(legacyHash, entry.hashHex);
}
