import {
  aesGcmDecryptString,
  aesGcmEncryptString,
  computeCanonicalSnapshotHashV3,
  constantTimeEqualStr,
  deriveRecoveryPepperKey,
  generateAuthenticityRefCode,
  generateBase32Secret,
  generatePlaintextRecoveryCodes,
  hashRecoveryCodeHmac,
  importAesGcmKeyFromBase64,
  randomChallengeBase64Url,
  sha256Hex,
  verifyRecoveryCodeEntry,
  verifyTotpCode
} from "./crypto.js";
import { verifyFirebaseIdToken } from "./firebaseAuth.js";
import { createMemorySecureIdBackendStore } from "./firestoreStore.js";
import {
  buildAssetLinksJson,
  buildAuthenticationOptions,
  buildRegistrationOptions,
  verifyAssertionWithRp,
  verifyRegistrationWithRp
} from "./webauthn.js";

const VALID_QR_PURPOSES = new Set([
  "AGREEMENT_INVITATION",
  "AGREEMENT_PARTICIPATION",
  "CROSS_DEVICE_SESSION_AUTH",
  "ACCOUNT_LINKING",
  "IN_PERSON_CONFIRMATION",
  "AGREEMENT_APPROVAL",
  "AGREEMENT_AUTHENTICITY"
]);

const CONTRACT_SCOPED_PURPOSES = new Set([
  "AGREEMENT_INVITATION",
  "AGREEMENT_PARTICIPATION",
  "IN_PERSON_CONFIRMATION",
  "AGREEMENT_APPROVAL"
]);

const SELF_SESSION_PURPOSES = new Set([
  "CROSS_DEVICE_SESSION_AUTH",
  "ACCOUNT_LINKING"
]);

const PEER_ONLY_PURPOSES = new Set([
  "IN_PERSON_CONFIRMATION",
  "AGREEMENT_APPROVAL"
]);

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}

function suppliedTargetMismatch(body, expectedTarget) {
  return body?.targetId !== undefined && body?.targetId !== null &&
    (typeof body.targetId !== "string" || body.targetId.trim() !== expectedTarget);
}

function escapeHtml(raw) {
  return String(raw ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function renderVerifyHtmlPage({ refCode, doc, presentedHash, presentedVersion }) {
  if (!doc) {
    return `<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>تحقق الوثيقة | Egy Cloud Secure ID</title>
<style>body{font-family:system-ui,sans-serif;background:#f8fafc;color:#0f172a;padding:24px;margin:0}.card{max-width:560px;margin:24px auto;background:#fff;border:1px solid #cbd5e1;border-radius:16px;padding:24px}.badge{display:inline-block;padding:6px 12px;border-radius:999px;background:#fee2e2;color:#991b1b;font-weight:700}</style>
</head><body><div class="card"><span class="badge">غير موجود في السجل الموثق</span>
<h2>المرجع: ${escapeHtml(refCode || "غير محدد")}</h2>
<p>لم يتم العثور على شهادة وثوقية مطابقة لهذا الرمز المرجعي.</p>
<p style="font-size:12px;color:#64748b">Zero-PII Public Authenticity Check — Egy Cloud Secure ID</p></div></body></html>`;
  }

  const revoked = Boolean(doc.revoked) || doc.status === "CANCELLED" || doc.status === "REVOKED";
  const storedHash = String(doc.snapshotHash || "").toLowerCase();
  const partialHash = /^[a-f0-9]{12}$/.test(presentedHash || "") && storedHash.length === 64 && constantTimeEqualStr(storedHash.slice(0, 12), presentedHash);
  const superseded =
    (presentedVersion && Number(doc.version) > Number(presentedVersion)) ||
    (presentedHash && !partialHash && !constantTimeEqualStr(storedHash, presentedHash));

  let badgeText = "سجل موثق وصالح";
  let badgeBg = "#dcfce7";
  let badgeColor = "#166534";
  if (revoked) {
    badgeText = "وثيقة ملغاة / مسحوبة";
    badgeBg = "#fee2e2";
    badgeColor = "#991b1b";
  } else if (superseded) {
    badgeText = "إصدار قديم (توجد نسخة أحدث)";
    badgeBg = "#fef3c7";
    badgeColor = "#92400e";
  } else if (partialHash) {
    badgeText = "مطابقة جزئية فقط للرابط القديم؛ لا تثبت تطابق العقد";
    badgeBg = "#fef3c7";
    badgeColor = "#92400e";
  }

  const pdfCount = Array.isArray(doc.exportedPdfSha256History)
    ? doc.exportedPdfSha256History.length
    : doc.exportedPdfSha256
      ? 1
      : 0;

  return `<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${escapeHtml(doc.refCode || refCode)} — تحقّق الوثيقة</title>
<style>body{font-family:system-ui,sans-serif;background:#f8fafc;color:#0f172a;padding:24px;margin:0}.card{max-width:600px;margin:24px auto;background:#fff;border:1px solid #cbd5e1;border-radius:16px;padding:24px}.badge{display:inline-block;padding:6px 14px;border-radius:999px;background:${badgeBg};color:${badgeColor};font-weight:700}.row{padding:8px 0;border-bottom:1px solid #f1f5f9;font-size:14px}.mono{font-family:monospace;font-size:12px;word-break:break-all}</style>
</head><body><div class="card">
<span class="badge">${badgeText}</span>
<h2>${escapeHtml(doc.agreementTitle || "اتفاقية موثقة")}</h2>
<div class="row"><strong>الرمز المرجعي:</strong> <span class="mono">${escapeHtml(doc.refCode || refCode)}</span></div>
<div class="row"><strong>الحالة:</strong> ${escapeHtml(doc.status)} (v${escapeHtml(doc.version)})</div>
<div class="row"><strong>عدد التوقيعات:</strong> ${escapeHtml(doc.signatureCount)} | <strong>الموافقات:</strong> ${escapeHtml(doc.approvalCount)}</div>
<div class="row"><strong>البصمة الرقمية (SHA-256):</strong><div class="mono">${escapeHtml(doc.snapshotHash)}</div></div>
<div class="row"><strong>بصمات PDF المبلّغ عنها (غير موثقة):</strong> ${escapeHtml(pdfCount)}</div>
<p style="font-size:12px;color:#64748b;margin-top:16px">بصمات PDF مبلّغ عنها من الجهاز ولا تثبت صحة الملف.</p>
</div></body></html>`;
}

async function parseJsonBody(request) {
  try {
    return await request.json();
  } catch {
    return null;
  }
}

function isFirestoreQuotaOrUnavailable(err) {
  const msg = String(err?.message || "");
  return /FIRESTORE_.*:(429|503)|RESOURCE_EXHAUSTED|QUOTA|UNAVAILABLE/i.test(msg);
}

function isFirestoreTxConflict(err) {
  const msg = String(err?.message || "");
  return /FIRESTORE_TX_COMMIT_FAILED:409|ABORTED/i.test(msg);
}

function isCommitUncertainError(err) {
  const msg = String(err?.message || "");
  return err?.uncertainCommit === true || /^FIRESTORE_TX_COMMIT_UNCERTAIN/i.test(msg);
}

function isUpstreamTimeoutError(err) {
  const msg = String(err?.message || "");
  return /^(FIRESTORE_REQUEST_TIMEOUT|OAUTH_TOKEN_TIMEOUT|JWKS_FETCH_TIMEOUT)/i.test(msg);
}

function shouldRethrowGatewayError(err) {
  return (
    isFirestoreQuotaOrUnavailable(err) ||
    isFirestoreTxConflict(err) ||
    isCommitUncertainError(err) ||
    isUpstreamTimeoutError(err)
  );
}

function isStrongAuthError(msg) {
  return String(msg || "").startsWith("STRONG_AUTH_");
}

const CONTRACT_STRONG_AUTH_METHODS = ["WEBAUTHN_PASSKEY", "SERVER_TOTP"];

const PROD_FIREBASE_PROJECT_ID = "gen-lang-client-0790708955";
// Non-confidential debug certificate previously exported in development artifacts; strictly banned in production.
const EXPORTED_NONCONFIDENTIAL_DEBUG_CERT_SHA256 =
  "b05870a41db33b5d0834b4337b9342424b88fa56474c9e26dd0619b97a44fa5c";
const EXPORTED_NONCONFIDENTIAL_DEBUG_APK_KEY_HASH =
  "android:apk-key-hash:sFhwpB2zO10INLQze5NCQkuI-lZHTJ4m3QYZuXpE-lw";

function isProductionDeployment(env = {}) {
  return (
    String(env.ENVIRONMENT || "").trim().toLowerCase() === "production" ||
    String(env.FIREBASE_PROJECT_ID || "").trim() === PROD_FIREBASE_PROJECT_ID
  );
}

function normalizeFingerprintHex(fp) {
  return String(fp || "").replace(/:/g, "").trim().toLowerCase();
}

const VALID_GRANT_ACTIONS = new Set([
  "CONTRACT_APPROVE",
  "CONTRACT_SIGN",
  "QR_CONSUME",
  "CREDENTIAL_MANAGE"
]);

function extractStrongAuthGrantId(body, request) {
  const fromBody = body?.strongAuthGrantId ? String(body.strongAuthGrantId).trim() : "";
  if (fromBody) return fromBody;
  const fromHdr = request?.headers?.get("X-SecureId-Strong-Auth-Grant")?.trim() || "";
  return fromHdr || null;
}

function extractSessionId(body, request) {
  const fromBody = body?.sessionId ? String(body.sessionId).trim() : "";
  if (fromBody) return fromBody.slice(0, 128);
  const fromHdr = request?.headers?.get("X-SecureId-Session-Id")?.trim() || "";
  return fromHdr ? fromHdr.slice(0, 128) : null;
}

async function hasActiveStrongFactor(store, uid) {
  const creds = await store.listUserCredentials(uid, false);
  if (Array.isArray(creds) && creds.some((c) => c.active)) return true;
  const totp = await store.getTotpState(uid);
  return Boolean(totp?.enabled);
}

function isSecurityHoldError(msg) {
  return msg === "RECOVERY_HOLD_ACTIVE_CANNOT_SIGN";
}

function extractGrantBinding(body, request) {
  const b = body?.binding && typeof body.binding === "object" ? body.binding : body || {};
  const rawAction = b.action ?? b.boundAction ?? body?.grantAction ?? null;
  const boundAction = rawAction ? String(rawAction).trim().toUpperCase() : null;
  if (boundAction && !VALID_GRANT_ACTIONS.has(boundAction)) {
    return { error: "INVALID_GRANT_BINDING" };
  }
  const rawTargetId = b.targetId ?? b.contractId ?? b.boundTargetId ?? body?.targetId ?? null;
  const boundTargetId = rawTargetId ? String(rawTargetId).trim().slice(0, 160) : null;
  const rawVer = b.contractVersion ?? b.boundContractVersion ?? body?.contractVersion ?? null;
  let boundContractVersion = null;
  if (rawVer !== null && rawVer !== undefined && rawVer !== "") {
    const parsed = Number(rawVer);
    if (!Number.isInteger(parsed) || parsed < 1 || parsed > 1000) {
      return { error: "INVALID_GRANT_BINDING" };
    }
    boundContractVersion = parsed;
  }
  const rawHash = b.snapshotHash ?? b.boundSnapshotHash ?? body?.snapshotHash ?? null;
  const boundSnapshotHash = rawHash ? String(rawHash).trim().toLowerCase().slice(0, 128) : null;
  const rawSessionId =
    b.sessionId ??
    b.boundSessionId ??
    body?.sessionId ??
    request?.headers?.get("X-SecureId-Session-Id") ??
    null;
  const boundSessionId = rawSessionId ? String(rawSessionId).trim().slice(0, 128) : null;
  const rawChallengeHash = b.challengeHash ?? b.boundChallengeHash ?? body?.challengeHash ?? null;
  const boundChallengeHash = rawChallengeHash
    ? String(rawChallengeHash).trim().toLowerCase().slice(0, 128)
    : null;

  return {
    boundAction,
    boundTargetId,
    boundContractVersion,
    boundSnapshotHash,
    boundSessionId,
    boundChallengeHash
  };
}

export function createSecureIdHandler({
  store = createMemorySecureIdBackendStore(),
  verifyToken = verifyFirebaseIdToken,
  nowProvider = () => Date.now()
} = {}) {
  return async function handleRequest(request, env = {}) {
    try {
      return await handleRequestInner(request, env);
    } catch (err) {
      if (isCommitUncertainError(err)) {
        return json(
          {
            error: "COMMIT_OUTCOME_UNCERTAIN",
            uncertainCommit: true,
            failClosed: true,
            retryable: false,
            guidance:
              "Firestore commit timed out or transport dropped after submission; refresh and inspect server state before trying again."
          },
          504
        );
      }
      if (isUpstreamTimeoutError(err)) {
        return json(
          {
            error: "UPSTREAM_TIMEOUT",
            uncertainCommit: false,
            failClosed: true,
            retryable: true
          },
          504
        );
      }
      if (isFirestoreQuotaOrUnavailable(err)) {
        return json(
          {
            error: "FIRESTORE_QUOTA_OR_UNAVAILABLE_FAIL_CLOSED",
            failClosed: true
          },
          503
        );
      }
      if (isFirestoreTxConflict(err)) {
        return json(
          {
            error: "CONCURRENT_MODIFICATION_CONFLICT",
            retryable: true
          },
          409
        );
      }
      return json(
        {
          error: "INTERNAL_SECURITY_GATEWAY_ERROR",
          detail: String(err?.message || "UNKNOWN_ERROR")
        },
        500
      );
    }
  };

  async function handleRequestInner(request, env = {}) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method.toUpperCase();

    if (method === "GET" && path === "/health") {
      return json({
        status: "ok",
        service: "egy-cloud-secure-id",
        webauthnLibrary: "@simplewebauthn/server",
        rpId: env.RP_ID || url.hostname,
        persistentStore: Boolean(store?.isPersistent),
        totpKeyConfigured: Boolean(env.TOTP_ENCRYPTION_KEY),
        recoveryPepperConfigured: Boolean(env.RECOVERY_PEPPER || env.TOTP_ENCRYPTION_KEY)
      });
    }

    if (method === "GET" && path === "/.well-known/assetlinks.json") {
      const pkg = env.ANDROID_PACKAGE_NAME || "com.aistudio.etafaqna.rqmxkp";
      const prodEnv = isProductionDeployment(env);
      const fp = (env.ANDROID_APK_SHA256_FINGERPRINT || "")
        .split(",")
        .map((s) => s.trim())
        .filter((s) => {
          if (!s) return false;
          if (prodEnv && normalizeFingerprintHex(s) === EXPORTED_NONCONFIDENTIAL_DEBUG_CERT_SHA256) {
            return false;
          }
          return true;
        });
      return json(buildAssetLinksJson(pkg, fp));
    }

    // The Android App Link opens the app when verified. If it is opened in a
    // browser instead, show generic instructions without reflecting the bearer
    // code or revealing any contract information.
    if (method === "GET" && path === "/join") {
      return new Response('<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>دعوة اتفاقنا</title></head><body><main><h1>دعوة اتفاقنا</h1><p>افتح رابط الدعوة على جهاز مثبت عليه تطبيق اتفاقنا، ثم سجّل الدخول بالحساب الموجّه إليه الدعوة.</p><p>لا تشارك رابط الدعوة أو رمزها مع الآخرين.</p></main></body></html>', {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
          "Referrer-Policy": "no-referrer",
          "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'; base-uri 'none'",
          "X-Content-Type-Options": "nosniff"
        }
      });
    }

    // Zero-cost browser verification endpoint for QR links embedded in PDFs
    if (method === "GET" && path === "/verify") {
      const refCode = String(url.searchParams.get("ref") || "").trim().toUpperCase();
      const presentedHash = url.searchParams.get("h")
        ? String(url.searchParams.get("h")).trim().toLowerCase()
        : null;
      const presentedVersion = url.searchParams.get("v")
        ? Number(url.searchParams.get("v"))
        : null;
      const doc = /^EC-[A-Z0-9-]+$/.test(refCode)
        ? await store.getAuthenticityProof(refCode)
        : null;
      const html = renderVerifyHtmlPage({ refCode, doc, presentedHash, presentedVersion });
      return new Response(html, {
        status: doc ? 200 : 404,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
          "X-Content-Type-Options": "nosniff"
        }
      });
    }

    // Public non-PII Agreement Authenticity document verification endpoint
    if (method === "POST" && path === "/v1/authenticity/verify-document") {
      const body = await parseJsonBody(request);
      const refCode = String(body?.refCode || "").trim().toUpperCase();
      if (!/^EC-[A-Z0-9-]+$/.test(refCode)) {
        return json({ error: "INVALID_REF_CODE" }, 400);
      }
      const doc = await store.getAuthenticityProof(refCode);
      if (!doc) {
        return json({
          found: false,
          refCode,
          verdict: "NOT_FOUND",
          recordVerified: false
        }, 404);
      }

      const presentedSnapshotHash = body?.presentedSnapshotHash
        ? String(body.presentedSnapshotHash).trim().toLowerCase()
        : null;
      const presentedVersion =
        body?.presentedVersion !== undefined && body?.presentedVersion !== null
          ? Number(body.presentedVersion)
          : null;
      const documentSha256 = body?.documentSha256
        ? String(body.documentSha256).trim().toLowerCase()
        : null;

      const revoked = Boolean(doc.revoked) || doc.status === "CANCELLED" || doc.status === "REVOKED";
      const storedHash = String(doc.snapshotHash || "").toLowerCase();
      const partialHash = /^[a-f0-9]{12}$/.test(presentedSnapshotHash || "") && storedHash.length === 64 &&
        constantTimeEqualStr(storedHash.slice(0, 12), presentedSnapshotHash);
      const superseded =
        (presentedVersion !== null && Number(doc.version) > presentedVersion) ||
        (presentedSnapshotHash !== null && !partialHash &&
          !constantTimeEqualStr(storedHash, presentedSnapshotHash));

      const knownPdfHashes = new Set();
      if (doc.exportedPdfSha256) knownPdfHashes.add(String(doc.exportedPdfSha256).trim().toLowerCase());
      if (Array.isArray(doc.exportedPdfSha256History)) {
        for (const h of doc.exportedPdfSha256History) {
          const clean = String(h || "").trim().toLowerCase();
          if (clean) knownPdfHashes.add(clean);
        }
      }

      // A member can submit a PDF hash at publish time: neither a match nor a
      // mismatch proves what bytes the server signed or generated.
      const reportedPdfHashMatch = documentSha256
        ? [...knownPdfHashes].some(expected => constantTimeEqualStr(expected, documentSha256))
        : null;
      const documentMatches = null;
      let verdict = "RECORD_VERIFIED";
      if (revoked) {
        verdict = "AGREEMENT_REVOKED";
      } else if (superseded) {
        verdict = "AGREEMENT_SUPERSEDED";
      } else if (documentSha256 || partialHash) {
        // Existing Android clients understand this fail-closed verdict.
        verdict = "UNAVAILABLE_OFFLINE";
      }

      return json({
        found: true,
        refCode: doc.refCode || refCode,
        agreementTitle: doc.agreementTitle,
        contractType: doc.contractType,
        snapshotHash: doc.snapshotHash,
        exportedPdfSha256: null,
        exportedPdfCount: 0,
        clientReportedPdfCount: knownPdfHashes.size,
        reportedPdfHashMatch,
        pdfHashTrustSource: "CLIENT_REPORTED_UNVERIFIED",
        partialSnapshotHashMatch: partialHash,
        version: doc.version,
        status: doc.status,
        signatureCount: doc.signatureCount,
        approvalCount: doc.approvalCount,
        revoked,
        superseded,
        documentMatches,
        verdict,
        updatedAtMs: doc.updatedAtMs
      });
    }

    // Public non-PII Agreement Authenticity lookup
    if (method === "GET" && path.startsWith("/v1/authenticity/")) {
      const refCode = decodeURIComponent(path.replace("/v1/authenticity/", ""))
        .trim()
        .toUpperCase();
      if (!/^EC-[A-Z0-9-]+$/.test(refCode)) {
        return json({ error: "INVALID_REF_CODE" }, 400);
      }
      const doc = await store.getAuthenticityProof(refCode);
      if (!doc) {
        return json({ found: false, refCode }, 404);
      }
      const knownPdfCount = Array.isArray(doc.exportedPdfSha256History)
        ? doc.exportedPdfSha256History.length
        : doc.exportedPdfSha256
          ? 1
          : 0;
      return json({
        found: true,
        refCode: doc.refCode || refCode,
        agreementTitle: doc.agreementTitle,
        contractType: doc.contractType,
        snapshotHash: doc.snapshotHash,
        exportedPdfSha256: null,
        exportedPdfCount: 0,
        clientReportedPdfCount: knownPdfCount,
        pdfHashTrustSource: "CLIENT_REPORTED_UNVERIFIED",
        version: doc.version,
        status: doc.status,
        signatureCount: doc.signatureCount,
        approvalCount: doc.approvalCount,
        revoked: Boolean(doc.revoked),
        updatedAtMs: doc.updatedAtMs
      });
    }

    // Production guard: reject unconfigured Firebase Project ID
    if (!env.FIREBASE_PROJECT_ID || !String(env.FIREBASE_PROJECT_ID).trim()) {
      return json({ error: "SERVER_MISCONFIGURED_FIREBASE_PROJECT_ID" }, 500);
    }

    // All /v1/* mutations and authenticated reads require verified Firebase ID token
    const authHeader = request.headers.get("Authorization") || "";
    const bearer = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    let caller;
    try {
      caller = await verifyToken(bearer, String(env.FIREBASE_PROJECT_ID).trim());
    } catch (err) {
      if (isUpstreamTimeoutError(err)) throw err;
      return json({ error: "UNAUTHORIZED", detail: err.message }, 401);
    }

    const rpId = env.RP_ID || url.hostname;
    const rpName = env.RP_NAME || "Egy Cloud Secure ID";
    const prodEnv = isProductionDeployment(env);
    const allowedOrigins = (env.RP_ORIGIN || "")
      .split(",")
      .map((s) => s.trim())
      .filter((s) => {
        if (!s) return false;
        if (prodEnv && s === EXPORTED_NONCONFIDENTIAL_DEBUG_APK_KEY_HASH) {
          return false;
        }
        return true;
      });

    // Contract membership may only be granted after the Worker has verified
    // possession of an invite and checked its binding to the parent contract.
    if (method === "POST" && path === "/v1/contracts/join") {
      const nowMs = nowProvider();
      const limit = await store.checkAndIncrementRateLimit(
        `invite_join:${caller.uid}`, 12, 10 * 60_000, nowMs
      );
      if (!limit.allowed) {
        return json({ error: "RATE_LIMITED", retryAfterMs: Math.max(0, limit.resetAtMs - nowMs) }, 429);
      }
      // Cloudflare sets this header at its edge. Hash it with a server-only
      // secret instead of storing a raw address. On local emulators the header
      // may be absent, in which case the authenticated-user limit still applies.
      const clientIp = (request.headers.get("CF-Connecting-IP") || "").trim();
      if (clientIp) {
        const pepper = env.RECOVERY_PEPPER || env.TOTP_ENCRYPTION_KEY;
        if (!pepper) return json({ error: "SERVICE_MISCONFIGURED" }, 503);
        const ipDigest = await sha256Hex(`invite-ip|${pepper}|${clientIp}`);
        const ipLimit = await store.checkAndIncrementRateLimit(
          `invite_join_ip:${ipDigest}`, 60, 10 * 60_000, nowMs
        );
        if (!ipLimit.allowed) {
          return json({ error: "RATE_LIMITED", retryAfterMs: Math.max(0, ipLimit.resetAtMs - nowMs) }, 429);
        }
      }
      const body = await parseJsonBody(request);
      const code = typeof body?.inviteCode === "string"
        ? body.inviteCode.trim().toUpperCase().replace(/ /g, "")
        : "";
      // Newly generated 24-character codes carry 120 random bits. Legacy short
      // invites are deliberately rejected rather than being brute-forceable.
      if (!/^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{24}$/.test(code)) {
        return json({ error: "INVITE_INVALID_OR_UNAVAILABLE" }, 404);
      }
      try {
        const joined = await store.joinContractByInvite({ inviteCode: code, uid: caller.uid, nowMs,
          principal: { email: caller.email, emailVerified: caller.emailVerified, phoneNumber: caller.phoneNumber } });
        return json(joined);
      } catch (err) {
        if (err?.message === "INVITE_INVALID_OR_UNAVAILABLE") {
          return json({ error: "INVITE_INVALID_OR_UNAVAILABLE" }, 404);
        }
        if (shouldRethrowGatewayError(err)) throw err;
        throw err;
      }
    }

    // ---------------------------------------------------------------------
    // WebAuthn / FIDO2 Passkey Endpoints (@simplewebauthn/server)
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/webauthn/register/options") {
      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "passkey_enroll")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const { securityEpoch, factorVersion } = await store.getSecurityState(caller.uid);
      if (await hasActiveStrongFactor(store, caller.uid)) {
        try {
          await store.peekStrongAuthGrant({
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: "passkey_enroll",
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: nowProvider()
          });
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }
      const challengeBytes = crypto.getRandomValues(new Uint8Array(32));
      const existing = await store.listUserCredentials(caller.uid, false);
      const options = await buildRegistrationOptions({
        rpId,
        rpName,
        user: {
          uid: caller.uid,
          email: caller.email,
          displayName: caller.name
        },
        challengeBytes,
        excludeCredentialIds: existing.map((c) => c.credentialId)
      });
      await store.saveWebAuthnChallenge(options.challenge, {
        uid: caller.uid,
        securityEpoch,
        factorVersion,
        type: "webauthn.create",
        expiresAtMs: nowProvider() + 120_000
      });
      return json({ options });
    }

    if (method === "POST" && path === "/v1/webauthn/register/verify") {
      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "passkey_enroll")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const cred = body?.credential;
      if (!cred?.id || !cred?.response?.clientDataJSON || !cred?.response?.attestationObject) {
        return json({ error: "INVALID_CREDENTIAL_PAYLOAD_MISSING_ATTESTATION" }, 400);
      }

      if (await hasActiveStrongFactor(store, caller.uid)) {
        try {
          await store.consumeStrongAuthGrant({
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: "passkey_enroll",
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: nowProvider()
          });
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }

      let decodedClient;
      try {
        decodedClient = JSON.parse(
          new TextDecoder().decode(
            Uint8Array.from(
              atob(cred.response.clientDataJSON.replace(/-/g, "+").replace(/_/g, "/")),
              (c) => c.charCodeAt(0)
            )
          )
        );
      } catch {
        return json({ error: "MALFORMED_CLIENT_DATA_JSON" }, 400);
      }

      const saved = await store.consumeWebAuthnChallenge(decodedClient.challenge);
      if (
        !saved ||
        saved.uid !== caller.uid ||
        saved.type !== "webauthn.create" ||
        nowProvider() > saved.expiresAtMs
      ) {
        return json({ error: "CHALLENGE_INVALID_OR_EXPIRED" }, 400);
      }

      let verifiedReg;
      try {
        verifiedReg = await verifyRegistrationWithRp({
          credential: cred,
          expectedChallenge: decodedClient.challenge,
          expectedOrigins: allowedOrigins,
          expectedRpId: rpId
        });
      } catch (err) {
        return json({ error: "WEBAUTHN_ATTESTATION_REJECTED", detail: err.message }, 400);
      }

      const fingerprint = (await sha256Hex(verifiedReg.credentialId)).slice(0, 32);
      const now = nowProvider();
      const record = {
        credentialId: verifiedReg.credentialId,
        uid: caller.uid,
        label: String(body.label || "Passkey").slice(0, 80),
        rpId: verifiedReg.rpId,
        alg: verifiedReg.alg,
        ktyName: verifiedReg.ktyName,
        aaguidHex: verifiedReg.aaguid,
        publicKeyFingerprint: fingerprint,
        publicKeyB64Url: verifiedReg.publicKeyB64Url,
        transports: verifiedReg.transports,
        signCount: verifiedReg.counter,
        credentialDeviceType: verifiedReg.credentialDeviceType,
        backupEligible: verifiedReg.credentialDeviceType === "multiDevice",
        backupState: verifiedReg.credentialBackedUp,
        active: true,
        createdAtMs: now,
        lastUsedAtMs: now
      };
      await store.saveCredential(record, { expectedSecurityEpoch: saved.securityEpoch ?? 0,
        expectedFactorVersion: saved.factorVersion ?? 0 });
      return json({
        credentialId: record.credentialId,
        uid: record.uid,
        label: record.label,
        rpId: record.rpId,
        alg: record.alg,
        ktyName: record.ktyName,
        credentialDeviceType: record.credentialDeviceType,
        publicKeyFingerprint: record.publicKeyFingerprint,
        signCount: record.signCount,
        backupEligible: record.backupEligible,
        backupState: record.backupState,
        active: record.active,
        createdAtMs: record.createdAtMs,
        lastUsedAtMs: record.lastUsedAtMs
      });
    }

    if (method === "GET" && path === "/v1/webauthn/credentials") {
      const list = await store.listUserCredentials(caller.uid, true);
      return json({
        credentials: list.map((c) => ({
          credentialId: c.credentialId,
          label: c.label,
          rpId: c.rpId,
          alg: c.alg,
          ktyName: c.ktyName || null,
          credentialDeviceType: c.credentialDeviceType || null,
          publicKeyFingerprint: c.publicKeyFingerprint,
          signCount: c.signCount,
          backupEligible: Boolean(c.backupEligible),
          backupState: Boolean(c.backupState),
          active: Boolean(c.active),
          createdAtMs: c.createdAtMs,
          lastUsedAtMs: c.lastUsedAtMs,
          revokedAtMs: c.revokedAtMs || null
        }))
      });
    }

    if (method === "PATCH" && path.startsWith("/v1/webauthn/credentials/")) {
      const credId = decodeURIComponent(path.replace("/v1/webauthn/credentials/", ""));
      const body = await parseJsonBody(request);
      const label = String(body?.label || "").trim().slice(0, 80);
      if (!label) return json({ error: "INVALID_LABEL" }, 400);
      const updated = await store.renameCredential(credId, caller.uid, label, nowProvider());
      if (!updated) return json({ error: "CREDENTIAL_NOT_FOUND_OR_FORBIDDEN" }, 404);
      return json({ credentialId: updated.credentialId, label: updated.label });
    }

    if (method === "DELETE" && path.startsWith("/v1/webauthn/credentials/")) {
      const credId = decodeURIComponent(path.replace("/v1/webauthn/credentials/", ""));
      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, credId)) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      if (await hasActiveStrongFactor(store, caller.uid)) {
        try {
          await store.consumeStrongAuthGrant({
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: credId,
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: nowProvider()
          });
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }
      const revoked = await store.revokeCredential(credId, caller.uid, nowProvider());
      if (!revoked) return json({ error: "CREDENTIAL_NOT_FOUND_OR_FORBIDDEN" }, 404);
      return json({ revoked: true, credentialId: revoked.credentialId, revokedAtMs: revoked.revokedAtMs });
    }

    if (method === "POST" && path === "/v1/webauthn/auth/options") {
      const securityEpoch = await store.getSecurityEpoch(caller.uid);
      const challengeBytes = crypto.getRandomValues(new Uint8Array(32));
      const existing = await store.listUserCredentials(caller.uid, false);
      const options = await buildAuthenticationOptions({
        rpId,
        challengeBytes,
        allowCredentials: existing
      });
      await store.saveWebAuthnChallenge(options.challenge, {
        uid: caller.uid,
        securityEpoch,
        type: "webauthn.get",
        expiresAtMs: nowProvider() + 120_000
      });
      return json({ options });
    }

    if (method === "POST" && path === "/v1/webauthn/auth/verify") {
      const rl = await store.checkAndIncrementRateLimit(
        `webauthn_auth:${caller.uid}`,
        20,
        5 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      const body = await parseJsonBody(request);
      const binding = extractGrantBinding(body, request);
      if (binding.error) {
        return json({ error: binding.error }, 400);
      }
      const assertion = body?.assertion;
      if (
        !assertion?.id ||
        !assertion?.response?.clientDataJSON ||
        !assertion?.response?.authenticatorData ||
        !assertion?.response?.signature
      ) {
        return json({ error: "INVALID_ASSERTION_PAYLOAD" }, 400);
      }

      let decodedClient;
      try {
        decodedClient = JSON.parse(
          new TextDecoder().decode(
            Uint8Array.from(
              atob(assertion.response.clientDataJSON.replace(/-/g, "+").replace(/_/g, "/")),
              (c) => c.charCodeAt(0)
            )
          )
        );
      } catch {
        return json({ error: "MALFORMED_CLIENT_DATA_JSON" }, 400);
      }

      const saved = await store.consumeWebAuthnChallenge(decodedClient.challenge);
      if (
        !saved ||
        saved.uid !== caller.uid ||
        saved.type !== "webauthn.get" ||
        nowProvider() > saved.expiresAtMs
      ) {
        return json({ error: "CHALLENGE_INVALID_OR_EXPIRED" }, 400);
      }

      const storedCred = await store.getCredential(assertion.id);
      if (!storedCred || storedCred.uid !== caller.uid || !storedCred.active) {
        return json({ error: "UNKNOWN_OR_REVOKED_CREDENTIAL" }, 403);
      }

      let verifiedAuth;
      try {
        verifiedAuth = await verifyAssertionWithRp({
          assertion,
          expectedChallenge: decodedClient.challenge,
          expectedOrigins: allowedOrigins,
          expectedRpId: rpId,
          storedCredential: storedCred
        });
      } catch (err) {
        const msg = String(err.message || "");
        const isCryptographicOrReplay =
          msg.includes("counter") ||
          msg.includes("SIGNATURE") ||
          msg.includes("CREDENTIAL_MISSING");
        return json(
          { error: isCryptographicOrReplay ? "WEBAUTHN_VERIFICATION_REJECTED" : "WEBAUTHN_ASSERTION_INVALID", detail: msg },
          isCryptographicOrReplay ? 403 : 400
        );
      }

      const now = nowProvider();
      await store.updateCredentialUsage(
        storedCred.credentialId,
        caller.uid,
        verifiedAuth.newCounter,
        now
      );
      const grantId = randomChallengeBase64Url(24);
      const grant = await store.createStrongAuthGrant({
        grantId,
        uid: caller.uid,
        authMethod: "WEBAUTHN_PASSKEY",
        credentialId: storedCred.credentialId,
        expectedSecurityEpoch: saved.securityEpoch ?? 0,
        boundAction: binding.boundAction,
        boundTargetId: binding.boundTargetId,
        boundContractVersion: binding.boundContractVersion,
        boundSnapshotHash: binding.boundSnapshotHash,
        boundSessionId: binding.boundSessionId,
        boundChallengeHash: binding.boundChallengeHash,
        nowMs: now,
        ttlMs: 300_000
      });
      return json({
        verified: true,
        credentialId: storedCred.credentialId,
        newCounter: verifiedAuth.newCounter,
        syncedZeroCounter: verifiedAuth.syncedZeroCounter,
        verifiedAtMs: now,
        strongAuthGrantId: grant.grantId,
        strongAuthGrantExpiresAtMs: grant.expiresAtMs,
        strongAuthMethod: grant.authMethod
      });
    }

    // ---------------------------------------------------------------------
    // Server-Side AES-256-GCM Encrypted TOTP Endpoints
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/totp/setup") {
      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "totp_setup")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const { securityEpoch, factorVersion } = await store.getSecurityState(caller.uid);
      if (await hasActiveStrongFactor(store, caller.uid)) {
        try {
          await store.peekStrongAuthGrant({
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: "totp_setup",
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: nowProvider()
          });
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }

      let aesKey;
      try {
        aesKey = await importAesGcmKeyFromBase64(env.TOTP_ENCRYPTION_KEY);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const existing = await store.getTotpState(caller.uid);
      const secretBase32 = generateBase32Secret(20);
      const issuer = "EgyCloudSecureID";
      const accountLabel = caller.email || caller.uid;
      const aad = `totp:${caller.uid}`;
      const encrypted = await aesGcmEncryptString(aesKey, secretBase32, aad);
      const now = nowProvider();

      await store.saveTotpState(caller.uid, {
        uid: caller.uid,
        enabled: Boolean(existing?.enabled),
        activeEncrypted: existing?.activeEncrypted || null,
        lastUsedStep: existing?.lastUsedStep ?? -1,
        pendingEncrypted: encrypted,
        pendingExpiresAtMs: now + 600_000,
        updatedAtMs: now
      }, { expectedSecurityEpoch: securityEpoch, expectedFactorVersion: factorVersion });

      const otpauthUri =
        `otpauth://totp/${encodeURIComponent(issuer)}:${encodeURIComponent(accountLabel)}` +
        `?secret=${secretBase32}&issuer=${encodeURIComponent(issuer)}&algorithm=SHA1&digits=6&period=30`;

      return json({
        otpauthUri,
        manualSecret: secretBase32,
        issuer,
        accountLabel,
        expiresInSeconds: 600
      });
    }

    if (method === "POST" && path === "/v1/totp/confirm") {
      const rl = await store.checkAndIncrementRateLimit(
        `totp:${caller.uid}`,
        5,
        15 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "TOTP_RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      let aesKey;
      try {
        aesKey = await importAesGcmKeyFromBase64(env.TOTP_ENCRYPTION_KEY);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "totp_setup")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const code = String(body?.code || "");
      const now = nowProvider();
      const requireGrant = await hasActiveStrongFactor(store, caller.uid);
      const grantParams = requireGrant
        ? {
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: "totp_setup",
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: now
          }
        : null;
      if (grantParams) {
        try {
          await store.peekStrongAuthGrant(grantParams);
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }

      let txResult;
      try {
        txResult = await store.confirmTotpTransaction(
          caller.uid,
          async (state) => {
            if (!state?.pendingEncrypted || now > state.pendingExpiresAtMs) {
              return { ok: false, reason: "TOTP_SETUP_EXPIRED_OR_MISSING", httpStatus: 400 };
            }
            const secretBase32 = await aesGcmDecryptString(
              aesKey,
              state.pendingEncrypted.ivB64Url,
              state.pendingEncrypted.ciphertextB64Url,
              `totp:${caller.uid}`
            );
            const check = await verifyTotpCode({
              secretBase32,
              code,
              nowMs: now,
              lastUsedStep: -1
            });
            if (!check.valid) {
              return { ok: false, reason: check.reason, httpStatus: 403 };
            }
            const secretFp = (await sha256Hex(secretBase32)).slice(0, 24);
            return {
              ok: true,
              matchedStep: check.matchedStep,
              totpSecretFingerprint: secretFp,
              totpAccountLabel: caller.email || caller.uid
            };
          },
          now,
          grantParams
        );
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 409);
      }
      if (!txResult.ok) {
        return json({ error: txResult.reason }, txResult.httpStatus || 403);
      }

      try { await store.resetRateLimit(`totp:${caller.uid}`, { maxRetries: 2 }); } catch { /* window expires */ }
      return json({ enabled: true, configuredAtMs: now, assuranceLevel: "SERVER_AES_GCM_TOTP" });
    }

    if (method === "POST" && path === "/v1/totp/verify") {
      const rl = await store.checkAndIncrementRateLimit(
        `totp:${caller.uid}`,
        5,
        15 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "TOTP_RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      let aesKey;
      try {
        aesKey = await importAesGcmKeyFromBase64(env.TOTP_ENCRYPTION_KEY);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const body = await parseJsonBody(request);
      const binding = extractGrantBinding(body, request);
      if (binding.error) {
        return json({ error: binding.error }, 400);
      }
      const code = String(body?.code || "");
      const now = nowProvider();
      const grantId = randomChallengeBase64Url(24);
      const txResult = await store.verifyTotpTransaction(
        caller.uid,
        async (state) => {
          if (!state?.enabled || !state?.activeEncrypted) {
            return { ok: false, reason: "TOTP_NOT_ENABLED", httpStatus: 404 };
          }
          const secretBase32 = await aesGcmDecryptString(
            aesKey,
            state.activeEncrypted.ivB64Url,
            state.activeEncrypted.ciphertextB64Url,
            `totp:${caller.uid}`
          );
          const check = await verifyTotpCode({
            secretBase32,
            code,
            nowMs: now,
            lastUsedStep: state.lastUsedStep ?? -1
          });
          if (!check.valid) {
            return { ok: false, reason: check.reason, httpStatus: 403 };
          }
          return { ok: true, matchedStep: check.matchedStep };
        },
        now,
        { grantId, binding }
      );
      if (!txResult.ok) {
        return json({ error: txResult.reason }, txResult.httpStatus || 403);
      }

      const grant = txResult.grant;
      try { await store.resetRateLimit(`totp:${caller.uid}`, { maxRetries: 2 }); } catch { /* window expires */ }
      return json({
        verified: true,
        verifiedAtMs: now,
        step: txResult.matchedStep,
        assuranceLevel: "SERVER_AES_GCM_TOTP",
        strongAuthGrantId: grant.grantId,
        strongAuthGrantExpiresAtMs: grant.expiresAtMs,
        strongAuthMethod: grant.authMethod
      });
    }

    if (method === "POST" && path === "/v1/totp/disable") {
      let aesKey;
      try {
        aesKey = await importAesGcmKeyFromBase64(env.TOTP_ENCRYPTION_KEY);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "totp_disable")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const code = String(body?.code || "").trim();
      const grantId = extractStrongAuthGrantId(body, request);
      const now = nowProvider();

      if (!code && grantId) {
        const grantParams = {
          grantId,
          uid: caller.uid,
          action: "CREDENTIAL_MANAGE",
          targetId: "totp_disable",
          sessionId: extractSessionId(body, request),
          allowedMethods: ["WEBAUTHN_PASSKEY"],
          nowMs: now
        };
        let txResult;
        try {
          txResult = await store.disableTotpTransaction(caller.uid, async () => ({ ok: true }), grantParams);
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
        if (!txResult.ok) {
          return json({ error: txResult.reason || "TOTP_VERIFICATION_REQUIRED_TO_DISABLE" }, txResult.httpStatus || 403);
        }
        return json({ disabled: true, disabledVia: "WEBAUTHN_PASSKEY" });
      }

      const txResult = await store.disableTotpTransaction(caller.uid, async (state) => {
        const secretBase32 = await aesGcmDecryptString(
          aesKey,
          state.activeEncrypted.ivB64Url,
          state.activeEncrypted.ciphertextB64Url,
          `totp:${caller.uid}`
        );
        const check = await verifyTotpCode({
          secretBase32,
          code,
          nowMs: now,
          lastUsedStep: state.lastUsedStep ?? -1
        });
        if (!check.valid) {
          return { ok: false, reason: "TOTP_VERIFICATION_REQUIRED_TO_DISABLE" };
        }
        return { ok: true };
      });
      if (!txResult.ok) {
        return json({ error: txResult.reason || "TOTP_VERIFICATION_REQUIRED_TO_DISABLE" }, 403);
      }
      return json({ disabled: true });
    }

    // ---------------------------------------------------------------------
    // Server-Side Peppered Salted HMAC-SHA256 Recovery Codes (<1ms Worker CPU)
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/recovery/generate") {
      const body = await parseJsonBody(request);
      if (suppliedTargetMismatch(body, "recovery_generate")) return json({ error: "STRONG_AUTH_GRANT_SCOPE_MISMATCH" }, 403);
      const { securityEpoch, factorVersion } = await store.getSecurityState(caller.uid);
      if (await hasActiveStrongFactor(store, caller.uid)) {
        try {
          await store.consumeStrongAuthGrant({
            grantId: extractStrongAuthGrantId(body, request),
            uid: caller.uid,
            action: "CREDENTIAL_MANAGE",
            targetId: "recovery_generate",
            sessionId: extractSessionId(body, request),
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs: nowProvider()
          });
        } catch (err) {
          if (shouldRethrowGatewayError(err)) throw err;
          return json({ error: err.message }, isStrongAuthError(err.message) ? 403 : 400);
        }
      }

      let pepperKey;
      try {
        pepperKey = await deriveRecoveryPepperKey(env);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const codes = generatePlaintextRecoveryCodes(8);
      const hashedEntries = [];
      for (const code of codes) {
        const hashed = await hashRecoveryCodeHmac(code, pepperKey);
        hashedEntries.push({ ...hashed, usedAtMs: null });
      }
      const now = nowProvider();
      await store.saveRecoveryState(caller.uid, {
        uid: caller.uid,
        scheme: "hmac_sha256_pepper_v1",
        codes: hashedEntries,
        generatedAtMs: now
      }, { expectedSecurityEpoch: securityEpoch, expectedFactorVersion: factorVersion });
      return json({
        codes,
        count: codes.length,
        scheme: "hmac_sha256_pepper_v1",
        generatedAtMs: now
      });
    }

    if (method === "POST" && path === "/v1/recovery/consume") {
      const rl = await store.checkAndIncrementRateLimit(
        `recovery:${caller.uid}`,
        5,
        15 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "RECOVERY_RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      let pepperKey;
      try {
        pepperKey = await deriveRecoveryPepperKey(env);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const body = await parseJsonBody(request);
      const binding = extractGrantBinding(body, request);
      if (binding.error) {
        return json({ error: binding.error }, 400);
      }
      if (
        binding.boundAction === "CONTRACT_APPROVE" ||
        binding.boundAction === "CONTRACT_SIGN" ||
        binding.boundAction === "QR_CONSUME" ||
        binding.boundAction === "CREDENTIAL_MANAGE"
      ) {
        return json({ error: "STRONG_AUTH_METHOD_NOT_ALLOWED" }, 403);
      }
      const candidate = String(body?.code || "");
      if (!candidate.trim()) {
        return json({ error: "MISSING_RECOVERY_CODE" }, 400);
      }

      const now = nowProvider();
      // Mint the ID before entering the transaction. Consuming the code and
      // creating its grant must commit together, or neither may take effect.
      const grantId = randomChallengeBase64Url(24);
      const outcome = await store.consumeMatchingRecoveryCode(
        caller.uid,
        async (entry) => verifyRecoveryCodeEntry(candidate, entry, pepperKey),
        now,
        { grantId, binding }
      );
      if (!outcome.ok) {
        return json({ error: outcome.reason }, 403);
      }
      const grant = outcome.grant;
      // A failure in cleanup must not conceal a successful, atomic consume.
      // Limit cleanup retries so the full request stays under Workers Free's
      // subrequest cap even when both preceding transactions contend.
      try {
        await store.resetRateLimit(`recovery:${caller.uid}`, { maxRetries: 2 });
      } catch {
        // The rate-limit window expires naturally; the code and grant already
        // committed and must be returned to the user.
      }
      return json({
        consumed: true,
        remainingCount: outcome.remainingCount,
        strongAuthGrantId: grant.grantId,
        strongAuthGrantExpiresAtMs: grant.expiresAtMs,
        strongAuthMethod: grant.authMethod
      });
    }

    if (method === "POST" && path === "/v1/recovery/reset-factors") {
      const now = nowProvider();
      const rl = await store.checkAndIncrementRateLimit(
        `recovery_reset:${caller.uid}`,
        3,
        30 * 60_000,
        now
      );
      if (!rl.allowed) {
        return json({ error: "RECOVERY_RATE_LIMITED", retryAfterMs: rl.resetAtMs - now }, 429);
      }

      let pepperKey;
      try {
        pepperKey = await deriveRecoveryPepperKey(env);
      } catch (err) {
        return json({ error: err.message }, 503);
      }

      const body = await parseJsonBody(request);
      const primaryCode = String(body?.primaryCode || "").trim();
      const secondaryCode = String(body?.secondaryCode || "").trim();
      if (!primaryCode || !secondaryCode) {
        return json({ error: "TWO_RECOVERY_CODES_REQUIRED" }, 400);
      }
      if (
        primaryCode.replace(/[\s-]+/g, "").toUpperCase() ===
        secondaryCode.replace(/[\s-]+/g, "").toUpperCase()
      ) {
        return json({ error: "DISTINCT_SECOND_RECOVERY_CODE_REQUIRED" }, 403);
      }

      const resetOutcome = await store.executeRecoveryFactorResetTransaction(caller.uid, {
        verifyPrimaryFn: (entry) => verifyRecoveryCodeEntry(primaryCode, entry, pepperKey),
        verifySecondaryFn: (entry) => verifyRecoveryCodeEntry(secondaryCode, entry, pepperKey),
        nowMs: now,
        holdDurationMs: 24 * 60 * 60 * 1000
      });
      if (!resetOutcome.ok) {
        return json({ error: resetOutcome.reason }, resetOutcome.httpStatus || 403);
      }

      try { await store.resetRateLimit(`recovery_reset:${caller.uid}`, { maxRetries: 2 }); } catch { /* window expires */ }
      return json({
        reset: true,
        revokedCredentialCount: resetOutcome.revokedCredentialCount,
        totpDisabled: resetOutcome.totpDisabled,
        remainingRecoveryCount: resetOutcome.remainingRecoveryCount,
        recoveryHoldUntilMs: resetOutcome.recoveryHoldUntilMs
      });
    }

    // ---------------------------------------------------------------------
    // Honest Identity Intake Status (NEVER self-grants legal/verified_id_selfie)
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/identity/status") {
      const rl = await store.checkAndIncrementRateLimit(
        `identity_status:${caller.uid}`,
        10,
        15 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      const body = await parseJsonBody(request);
      const now = nowProvider();

      if (body?.clear === true) {
        await store.saveUserIdentityVerification(caller.uid, {
          verificationStatus: "unverified",
          verifiedAt: null,
          legalKycVerified: false,
          faceMatch1to1Performed: false,
          antiSpoofingPerformed: false,
          updatedAt: { __firestoreTimestampMs: now }
        });
        return json({
          verificationStatus: "unverified",
          verifiedAtMs: null,
          duplicateDetected: false,
          legalKycVerified: false,
          faceMatch1to1Performed: false,
          antiSpoofingPerformed: false
        });
      }

      const rawDocType = String(body?.docType || "EGYPT_NATIONAL_ID").trim();
      const docType =
        rawDocType === "EGYPTIAN_NATIONAL_ID" ? "EGYPT_NATIONAL_ID" : rawDocType;
      if (!["EGYPT_NATIONAL_ID", "PASSPORT", "OTHER_ID"].includes(docType)) {
        return json({ error: "INVALID_DOC_TYPE" }, 400);
      }
      const documentDigest = String(body?.documentDigest || "").trim().toLowerCase();
      if (!/^[a-f0-9]{64}$/.test(documentDigest)) {
        return json({ error: "INVALID_DOCUMENT_DIGEST" }, 400);
      }
      const proofHash = String(body?.proofHash || "").trim().toLowerCase();
      if (!/^[a-f0-9]{32,128}$/.test(proofHash)) {
        return json({ error: "INVALID_PROOF_HASH" }, 400);
      }

      const isExpired = Boolean(body?.isExpired);
      const qualityAcceptable = body?.qualityAcceptable !== false;

      const matches = await store.findUsersByDocumentDigest(documentDigest);
      const duplicateDetected = matches.some((m) => m.uid && m.uid !== caller.uid);

      // Phase 4 Security Gate: client-reported checks CANNOT self-grant verified_id_selfie or verifiedAt.
      // Client device check produces only "rejected" (failed quality/expired) or "pending_review".
      let status = "pending_review";
      let reviewNote = String(body?.reviewNote || "").trim().slice(0, 240);

      if (isExpired || !qualityAcceptable) {
        status = "rejected";
        if (!reviewNote) {
          reviewNote = isExpired ? "الوثيقة منتهية الصلاحية" : "جودة الصورة أو القراءة غير كافية";
        }
      } else if (duplicateDetected) {
        status = "pending_review";
        reviewNote = reviewNote
          ? `${reviewNote} | تم رصد تطابق محتمل لبصمة الوثيقة`
          : "قيد المراجعة — تم رصد تطابق محتمل لبصمة الوثيقة في حساب آخر";
      } else {
        status = "pending_review";
        reviewNote = reviewNote
          ? `${reviewNote} (فحص جهاز محلي — لا يمثل توثيقًا قانونيًا أو مطابقة وجه 1:1)`
          : "اكتمل الفحص المحلي الأولي — بانتظار المراجعة اليدوية (التوثيق القانوني eKYC ومطابقة 1:1 غير متاحين)";
      }

      const payload = {
        verificationStatus: status,
        verificationIdHash: proofHash,
        identityDocType: docType,
        identityDocumentDigest: documentDigest,
        identityReviewNote: reviewNote.slice(0, 240),
        legalKycVerified: false,
        faceMatch1to1Performed: false,
        antiSpoofingPerformed: false,
        verifiedAt: null,
        updatedAt: { __firestoreTimestampMs: now }
      };
      await store.saveUserIdentityVerification(caller.uid, payload);

      return json({
        verificationStatus: status,
        verificationIdHash: proofHash,
        identityDocType: docType,
        identityReviewNote: payload.identityReviewNote,
        duplicateDetected,
        legalKycVerified: false,
        faceMatch1to1Performed: false,
        antiSpoofingPerformed: false,
        verifiedAtMs: null
      });
    }

    // ---------------------------------------------------------------------
    // Authoritative Contract Approval, Signing, Completion & Member Sync
    // ---------------------------------------------------------------------

    const approveMatch = path.match(/^\/v1\/contracts\/([^/]+)\/approve$/);
    if (method === "POST" && approveMatch) {
      const contractId = decodeURIComponent(approveMatch[1]);
      const body = await parseJsonBody(request);
      const strongAuthGrantId = body?.strongAuthGrantId
        ? String(body.strongAuthGrantId).trim()
        : null;
      if (!strongAuthGrantId) {
        return json({ error: "STRONG_AUTH_GRANT_REQUIRED" }, 403);
      }

      const authMethod = String(body?.authMethod || "SERVER_STRONG_AUTH").slice(0, 64);
      const approverName = String(
        body?.approverName || caller.name || caller.email?.split("@")[0] || "عضو"
      ).slice(0, 80);
      const expectedSnapshotHash = body?.expectedSnapshotHash
        ? String(body.expectedSnapshotHash).trim().toLowerCase()
        : null;
      const expectedVersion =
        body?.expectedVersion !== undefined && body?.expectedVersion !== null
          ? Number(body.expectedVersion)
          : null;
      const sessionId =
        body?.sessionId
          ? String(body.sessionId).trim().slice(0, 128)
          : request.headers.get("X-SecureId-Session-Id")?.trim().slice(0, 128) || null;

      try {
        const now = nowProvider();
        const txOut = await store.approveContractTransaction({
          contractId,
          uid: caller.uid,
          approverName,
          authMethod,
          strongAuthGrantId,
          requireStrongAuthGrant: true,
          expectedSnapshotHash,
          expectedVersion,
          sessionId,
          nowMs: now
        });

        const refCode =
          txOut.contract.authenticityRefCode ||
          (await generateAuthenticityRefCode(contractId, txOut.authoritativeHash));
        await store.saveAuthenticityProof(refCode, {
          refCode,
          contractId,
          agreementTitle: String(txOut.contract.title || "").slice(0, 120),
          contractType: String(txOut.contract.contractType || "GENERAL").slice(0, 40),
          snapshotHash: txOut.authoritativeHash,
          version: txOut.version,
          status: String(txOut.contract.status || "PENDING_APPROVALS"),
          signatureCount: Number(txOut.contract.signatureCount || 0),
          approvalCount: txOut.activeApprovalCount,
          revoked: false,
          updatedAtMs: now
        });

        return json({
          approved: true,
          approval: txOut.approval,
          authoritativeHash: txOut.authoritativeHash,
          version: txOut.version,
          activeApprovalCount: txOut.activeApprovalCount
        });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const msg = String(err.message || "");
        const status =
          msg === "FORBIDDEN_NOT_CONTRACT_MEMBER" || isStrongAuthError(msg) || isSecurityHoldError(msg)
            ? 403
            : msg === "CONTRACT_NOT_FOUND"
              ? 404
              : 409;
        return json({ error: msg }, status);
      }
    }

    const signMatch = path.match(/^\/v1\/contracts\/([^/]+)\/sign$/);
    if (method === "POST" && signMatch) {
      const contractId = decodeURIComponent(signMatch[1]);
      const body = await parseJsonBody(request);
      const strongAuthGrantId = body?.strongAuthGrantId
        ? String(body.strongAuthGrantId).trim()
        : null;
      if (!strongAuthGrantId) {
        return json({ error: "STRONG_AUTH_GRANT_REQUIRED" }, 403);
      }

      const signatureSvgPath = String(body?.signatureSvgPath || "");
      if (signatureSvgPath.length < 3 || signatureSvgPath.length > 25000) {
        return json({ error: "INVALID_SIGNATURE_SVG_PATH" }, 400);
      }
      const cleanSigImage =
        typeof body?.signatureImageBase64 === "string" &&
        body.signatureImageBase64.trim().length > 0 &&
        body.signatureImageBase64.trim().length <= 80000
          ? body.signatureImageBase64.trim()
          : null;

      const expectedSnapshotHash = body?.expectedSnapshotHash
        ? String(body.expectedSnapshotHash).trim().toLowerCase()
        : null;

      const signerName = String(
        body?.signerName || caller.name || caller.email?.split("@")[0] || "طرف"
      ).slice(0, 80);
      const signerEmail = String(caller.email || `${caller.uid}@etafaqna.local`).slice(0, 120);
      const deviceModel = String(body?.deviceModel || "Android Device").slice(0, 80);
      const sessionId =
        body?.sessionId
          ? String(body.sessionId).trim().slice(0, 128)
          : request.headers.get("X-SecureId-Session-Id")?.trim().slice(0, 128) || null;

      try {
        const now = nowProvider();
        const txOut = await store.signContractTransaction({
          contractId,
          uid: caller.uid,
          signerName,
          signerEmail,
          verifiedPhone: body?.verifiedPhone ? String(body.verifiedPhone).slice(0, 32) : null,
          phoneVerified: Boolean(body?.verifiedPhone),
          signatureSvgPath,
          signatureImageBase64: cleanSigImage,
          deviceModel,
          strongAuthGrantId,
          requireStrongAuthGrant: true,
          expectedSnapshotHash,
          sessionId,
          nowMs: now
        });

        await store.saveAuthenticityProof(txOut.refCode, {
          refCode: txOut.refCode,
          contractId,
          agreementTitle: String(txOut.contract.title || "").slice(0, 120),
          contractType: String(txOut.contract.contractType || "GENERAL").slice(0, 40),
          snapshotHash: txOut.authoritativeHash,
          version: txOut.version,
          status: txOut.nextStatus,
          signatureCount: txOut.validSigCount,
          approvalCount: txOut.validApprovalCount,
          revoked: false,
          updatedAtMs: now
        });

        return json({
          signed: true,
          contractStatus: txOut.nextStatus,
          signatureCount: txOut.validSigCount,
          approvalCount: txOut.validApprovalCount,
          authoritativeHash: txOut.authoritativeHash,
          signatureHash: txOut.signature.signatureHash,
          refCode: txOut.refCode,
          verificationStatus: txOut.signature.verificationStatus,
          signedAtMs: now
        });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const msg = String(err.message || "");
        const status =
          msg === "FORBIDDEN_NOT_CONTRACT_MEMBER" || isStrongAuthError(msg) || isSecurityHoldError(msg)
            ? 403
            : msg === "CONTRACT_NOT_FOUND"
              ? 404
              : 409;
        return json({ error: msg }, status);
      }
    }

    const completeMatch = path.match(/^\/v1\/contracts\/([^/]+)\/complete$/);
    if (method === "POST" && completeMatch) {
      const contractId = decodeURIComponent(completeMatch[1]);
      const body = await parseJsonBody(request);
      const actorName = String(
        body?.actorName || caller.name || caller.email?.split("@")[0] || "عضو"
      ).slice(0, 80);
      const deviceModel = String(body?.deviceModel || "Android Device").slice(0, 80);
      try {
        const now = nowProvider();
        const txOut = await store.completeContractTransaction({
          contractId,
          uid: caller.uid,
          actorName,
          deviceModel,
          nowMs: now
        });

        await store.saveAuthenticityProof(txOut.refCode, {
          refCode: txOut.refCode,
          contractId,
          agreementTitle: String(txOut.contract.title || "").slice(0, 120),
          contractType: String(txOut.contract.contractType || "GENERAL").slice(0, 40),
          snapshotHash: txOut.authoritativeHash,
          version: txOut.version,
          status: "COMPLETED",
          signatureCount: txOut.validSigCount,
          approvalCount: txOut.validApprovalCount,
          revoked: false,
          updatedAtMs: now
        });

        return json({
          completed: true,
          contractStatus: "COMPLETED",
          refCode: txOut.refCode,
          authoritativeHash: txOut.authoritativeHash,
          signatureCount: txOut.validSigCount,
          approvalCount: txOut.validApprovalCount,
          completedAtMs: now
        });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const msg = String(err.message || "");
        const status =
          msg === "FORBIDDEN_NOT_CONTRACT_MEMBER"
            ? 403
            : msg === "CONTRACT_NOT_FOUND"
              ? 404
              : 409;
        return json({ error: msg }, status);
      }
    }

    const syncMembersMatch = path.match(/^\/v1\/contracts\/([^/]+)\/sync-members$/);
    if (method === "POST" && syncMembersMatch) {
      const contractId = decodeURIComponent(syncMembersMatch[1]);
      try {
        const res = await store.syncSignatureMembersTransaction({ contractId, uid: caller.uid });
        return json({ synced: true, ...res });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const msg = String(err.message || "");
        const status =
          msg === "FORBIDDEN_NOT_CONTRACT_MEMBER"
            ? 403
            : msg === "CONTRACT_NOT_FOUND"
              ? 404
              : 409;
        return json({ error: msg }, status);
      }
    }

    // ---------------------------------------------------------------------
    // QR Challenges & Contract Authorization
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/qr/challenges") {
      const rl = await store.checkAndIncrementRateLimit(
        `qr_create:${caller.uid}`,
        30,
        5 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      const body = await parseJsonBody(request);
      const purpose = String(body?.purpose || "");
      if (!VALID_QR_PURPOSES.has(purpose)) {
        return json({ error: "INVALID_QR_PURPOSE" }, 400);
      }

      const targetContractId = body?.targetContractId ? String(body.targetContractId).trim() : null;
      if (CONTRACT_SCOPED_PURPOSES.has(purpose)) {
        if (!targetContractId) {
          return json({ error: "MISSING_TARGET_CONTRACT_ID" }, 400);
        }
        const contract = await store.getContract(targetContractId);
        if (!contract || !Array.isArray(contract.memberUids) || !contract.memberUids.includes(caller.uid)) {
          return json({ error: "FORBIDDEN_NOT_CONTRACT_MEMBER" }, 403);
        }
      }

      const maxTtlSec = purpose === "AGREEMENT_AUTHENTICITY" ? 31_622_400 : 600;
      const requestedTtlSec = Number(body?.ttlSeconds || 120);
      const ttlMs = Math.max(30, Math.min(requestedTtlSec, maxTtlSec)) * 1000;

      const token = randomChallengeBase64Url(20);
      const challengeHash = await sha256Hex(token);
      const now = nowProvider();
      const doc = {
        challengeHash,
        purpose,
        issuerUid: caller.uid,
        targetContractId,
        targetSessionId: body?.targetSessionId ? String(body.targetSessionId).slice(0, 128) : null,
        agreementSnapshotHash: body?.agreementSnapshotHash ? String(body.agreementSnapshotHash).slice(0, 128) : null,
        agreementVersion: body?.agreementVersion ? Number(body.agreementVersion) : null,
        status: "ACTIVE",
        createdAtMs: now,
        expiresAtMs: now + ttlMs
      };
      await store.saveQrChallenge(challengeHash, doc);
      return json({
        challengeHash,
        token,
        expiresAtMs: doc.expiresAtMs,
        purpose: doc.purpose
      });
    }

    if (method === "POST" && path === "/v1/qr/challenges/revoke") {
      const body = await parseJsonBody(request);
      let challengeHash = body?.challengeHash ? String(body.challengeHash).trim().toLowerCase() : "";
      if (!challengeHash && body?.token) {
        challengeHash = await sha256Hex(String(body.token));
      }
      if (!/^[a-f0-9]{64}$/.test(challengeHash)) {
        return json({ error: "INVALID_CHALLENGE_HASH" }, 400);
      }
      try {
        const revoked = await store.revokeQrChallenge(challengeHash, caller.uid, nowProvider());
        return json({ revoked: true, challenge: revoked });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const msg = String(err.message || "");
        const status =
          msg === "FORBIDDEN_QR_NOT_ISSUER"
            ? 403
            : msg === "QR_NOT_FOUND"
              ? 404
              : 409;
        return json({ error: msg }, status);
      }
    }

    if (method === "POST" && path === "/v1/qr/challenges/consume") {
      const rl = await store.checkAndIncrementRateLimit(
        `qr_consume:${caller.uid}`,
        20,
        5 * 60_000,
        nowProvider()
      );
      if (!rl.allowed) {
        return json({ error: "RATE_LIMITED", retryAfterMs: rl.resetAtMs - nowProvider() }, 429);
      }

      const body = await parseJsonBody(request);
      if (!body?.token || !body?.expectedPurpose) {
        return json({ error: "MISSING_TOKEN_OR_PURPOSE" }, 400);
      }
      if (!VALID_QR_PURPOSES.has(body.expectedPurpose)) {
        return json({ error: "INVALID_QR_PURPOSE" }, 400);
      }
      const challengeHash = await sha256Hex(body.token);
      const current = await store.getQrChallenge(challengeHash);
      if (!current) return json({ error: "QR_NOT_FOUND" }, 404);
      if (current.purpose !== body.expectedPurpose) return json({ error: "QR_PURPOSE_MISMATCH" }, 409);

      if (
        (current.purpose === "IN_PERSON_CONFIRMATION" || current.purpose === "AGREEMENT_APPROVAL") &&
        current.targetContractId
      ) {
        const contract = await store.getContract(current.targetContractId);
        if (contract && (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(caller.uid))) {
          return json({ error: "FORBIDDEN_NOT_CONTRACT_MEMBER" }, 403);
        }
      }

      const requireStrongAuthGrant =
        SELF_SESSION_PURPOSES.has(current.purpose) || PEER_ONLY_PURPOSES.has(current.purpose);
      const strongAuthGrantId = body?.strongAuthGrantId
        ? String(body.strongAuthGrantId).trim()
        : null;
      if (requireStrongAuthGrant && !strongAuthGrantId) {
        return json({ error: "STRONG_AUTH_GRANT_REQUIRED" }, 403);
      }

      const sessionId =
        body?.sessionId
          ? String(body.sessionId).trim().slice(0, 128)
          : request.headers.get("X-SecureId-Session-Id")?.trim().slice(0, 128) || null;
      const allowedMethods = CONTRACT_STRONG_AUTH_METHODS;

      try {
        const consumed = await store.consumeQrChallenge(challengeHash, caller.uid, nowProvider(), {
          requireSelfOwner: SELF_SESSION_PURPOSES.has(current.purpose),
          forbidSelfScan: PEER_ONLY_PURPOSES.has(current.purpose),
          requireStrongAuthGrant,
          strongAuthGrantId,
          sessionId,
          allowedMethods
        });
        return json({ consumed: true, challenge: consumed });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        const code =
          err.message === "QR_SESSION_OWNER_MISMATCH" ||
          err.message === "QR_SELF_SCAN_FORBIDDEN" ||
          isStrongAuthError(err.message) ||
          isSecurityHoldError(err.message)
            ? 403
            : 409;
        return json({ error: err.message }, code);
      }
    }

    // ---------------------------------------------------------------------
    // Authenticated Authenticity Proof Publisher (Authoritative against contract)
    // ---------------------------------------------------------------------

    if (method === "POST" && path === "/v1/authenticity/publish") {
      const body = await parseJsonBody(request);
      const refCode = String(body?.refCode || "").trim().toUpperCase();
      const contractId = String(body?.contractId || "").trim();
      if (!/^EC-[A-Z0-9-]+$/.test(refCode) || !contractId) {
        return json({ error: "INVALID_AUTHENTICITY_PAYLOAD" }, 400);
      }
      const contract = await store.getContract(contractId);
      if (!contract || !Array.isArray(contract.memberUids) || !contract.memberUids.includes(caller.uid)) {
        return json({ error: "FORBIDDEN_NOT_CONTRACT_MEMBER" }, 403);
      }
      const wantRevoked = Boolean(body?.revoked);
      if (wantRevoked && contract.creatorId !== caller.uid) {
        return json({ error: "ONLY_CREATOR_MAY_REVOKE_PROOF" }, 403);
      }

      const exportedPdfSha256 = body?.exportedPdfSha256
        ? String(body.exportedPdfSha256).trim().toLowerCase()
        : null;
      if (exportedPdfSha256 && !/^[a-f0-9]{64}$/.test(exportedPdfSha256)) {
        return json({ error: "INVALID_EXPORTED_PDF_SHA256" }, 400);
      }

      const authoritativeHash =
        typeof contract.terms === "string" && contract.terms.length > 0
          ? await computeCanonicalSnapshotHashV3(contract)
          : String(contract.snapshotHash || "");
      if (!authoritativeHash) {
        return json({ error: "CONTRACT_SNAPSHOT_HASH_MISSING" }, 409);
      }

      // Existing contracts retain their historical reference. New references
      // are derived by the server, preventing reservation of another code.
      const expectedRefCode = String(contract.authenticityRefCode ||
        await generateAuthenticityRefCode(contractId, authoritativeHash)).trim().toUpperCase();
      if (!constantTimeEqualStr(refCode, expectedRefCode)) {
        return json({ error: "AUTHENTICITY_REFERENCE_CONFLICT" }, 409);
      }

      const approvalCount = await store.countActiveContractApprovals(
        contractId,
        contract,
        authoritativeHash
      );

      const now = nowProvider();
      const proof = {
        refCode,
        contractId,
        agreementTitle: String(contract.title || "").slice(0, 120),
        contractType: String(contract.contractType || "GENERAL").slice(0, 40),
        snapshotHash: authoritativeHash,
        exportedPdfSha256,
        version: Number(contract.version || 1),
        status: String(contract.status || "DRAFT").slice(0, 40),
        signatureCount: Number(contract.signatureCount || 0),
        approvalCount,
        revoked: wantRevoked,
        updatedAtMs: now
      };
      try {
        const saved = await store.saveAuthenticityProof(refCode, proof);
        return json({ published: true, ...saved, exportedPdfSha256: null, exportedPdfSha256History: [], pdfHashTrustSource: "CLIENT_REPORTED_UNVERIFIED" });
      } catch (err) {
        if (shouldRethrowGatewayError(err)) throw err;
        return json({ error: err.message }, 409);
      }
    }

    return json({ error: "NOT_FOUND" }, 404);
  }
}
