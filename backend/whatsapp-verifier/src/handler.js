import {
  extractVerificationToken,
  generateChallengeToken,
  generateId,
  hashPhone,
  hashToken,
  sha256Hex,
  timingSafeEqualAscii,
  verifyMetaHubSignature
} from "./crypto.js";
import {
  maskE164,
  normalizePhoneToE164,
  normalizeWebhookSenderE164
} from "./phone.js";

const DEFAULT_TTL_MS = 5 * 60 * 1000;
const DEFAULT_REAUTH_MAX_AGE_SEC = 300;
const DEFAULT_COOLDOWN_MS = 45 * 1000;
const DEFAULT_PER_UID_HOUR = 5;
const DEFAULT_PER_PHONE_HOUR = 5;
const DEFAULT_PER_IP_HOUR = 15;
const DEFAULT_MAX_ATTEMPTS = 3;

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}

function parseIntEnv(env, key, fallback) {
  const parsed = parseInt(String(env[key] || ""), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}

function buildOfficialWaMeUrl(businessE164, token) {
  const digits = String(businessE164 || "").replace(/[^\d]/g, "");
  const messageText =
    `تحقق اتفقنا\nرمز التوثيق: ${token}\n(صالح لمدة 5 دقائق — أرسل هذه الرسالة كما هي)`;
  return {
    waMeUrl: `https://wa.me/${digits}?text=${encodeURIComponent(messageText)}`,
    messagePreview: messageText
  };
}

export async function handleRequest(request, env, deps) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";
  const method = request.method.toUpperCase();
  const nowMs = typeof deps.now === "function" ? deps.now() : Date.now();
  const legacyWhatsappEnabled =
    String(env?.LEGACY_WHATSAPP_ENABLED || "").trim().toLowerCase() === "true";

  try {
    if (method === "GET" && path === "/v1/health") {
      return jsonResponse({
        ok: true,
        service: "egy-cloud-whatsapp-verification",
        legacyEnabled: legacyWhatsappEnabled,
        configuredBusinessNumber: Boolean(env.WHATSAPP_BUSINESS_E164)
      });
    }

    const isLegacyWhatsappRoute =
      ((method === "GET" || method === "POST") && path === "/v1/webhook") ||
      (method === "POST" && (path === "/v1/challenges" || path === "/v1/challenges/cancel")) ||
      (method === "GET" && path.startsWith("/v1/challenges/"));

    if (isLegacyWhatsappRoute && !legacyWhatsappEnabled) {
      return jsonResponse(
        {
          error: "LEGACY_WHATSAPP_DISABLED",
          message: "Legacy WhatsApp verification endpoints are disabled by default."
        },
        410
      );
    }

    if (method === "GET" && path === "/v1/webhook") {
      return handleWebhookSubscribe(url, env);
    }

    if (method === "POST" && path === "/v1/webhook") {
      return await handleInboundWebhook(request, env, deps, nowMs);
    }

    if (method === "POST" && path === "/v1/challenges") {
      return await handleCreateChallenge(request, env, deps, nowMs);
    }

    if (method === "POST" && path === "/v1/challenges/cancel") {
      return await handleCancelChallenge(request, env, deps, nowMs);
    }

    if (method === "GET" && path.startsWith("/v1/challenges/")) {
      const challengeId = path.slice("/v1/challenges/".length).trim();
      return await handleGetChallengeStatus(request, challengeId, env, deps, nowMs);
    }

    return jsonResponse({ error: "NOT_FOUND", message: "Endpoint not found." }, 404);
  } catch (err) {
    console.error("Unhandled worker error:", err?.message || "unknown");
    return jsonResponse({ error: "INTERNAL_ERROR", message: "Internal verification error." }, 500);
  }
}

function handleWebhookSubscribe(url, env) {
  const mode = url.searchParams.get("hub.mode") || "";
  const token = url.searchParams.get("hub.verify_token") || "";
  const challenge = url.searchParams.get("hub.challenge") || "";
  const expected = String(env.META_WEBHOOK_VERIFY_TOKEN || "");

  if (mode === "subscribe" && expected && timingSafeEqualAscii(token, expected)) {
    return new Response(challenge, {
      status: 200,
      headers: { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "no-store" }
    });
  }
  return new Response("Forbidden", { status: 403 });
}

async function authenticateBearerUser(request, env, deps, nowMs) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return { error: jsonResponse({ error: "UNAUTHORIZED", message: "Missing Bearer token." }, 401) };
  }
  const idToken = authHeader.slice(7).trim();
  try {
    const user = await deps.verifyIdToken(idToken, {
      projectId: env.FIREBASE_PROJECT_ID,
      nowMs
    });
    return { user };
  } catch (e) {
    return {
      error: jsonResponse(
        { error: "UNAUTHORIZED", message: "جلسة المصادقة غير صالحة أو منتهية." },
        401
      )
    };
  }
}

async function handleCreateChallenge(request, env, deps, nowMs) {
  const authRes = await authenticateBearerUser(request, env, deps, nowMs);
  if (authRes.error) return authRes.error;
  const authUser = authRes.user;

  if (!env.WHATSAPP_BUSINESS_E164 || !env.PHONE_HASH_PEPPER) {
    return jsonResponse(
      { error: "SERVICE_MISCONFIGURED", message: "خدمة التحقق عبر واتساب غير مكتملة الإعداد على الخادم." },
      503
    );
  }

  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResponse({ error: "BAD_REQUEST", message: "Invalid JSON body." }, 400);
  }

  const normalized = normalizePhoneToE164(body?.countryCode, body?.phoneNumber);
  if (!normalized.ok) {
    return jsonResponse(
      { error: normalized.errorCode, message: normalized.errorMessage },
      400
    );
  }

  const store = deps.store;
  const phoneHash = await hashPhone(normalized.e164, env.PHONE_HASH_PEPPER);

  // Reauthentication check before changing an already-verified WhatsApp number
  const existingProfile = await store.getUser(authUser.uid);
  const reauthMaxAgeSec = parseIntEnv(env, "REAUTH_MAX_AGE_SEC", DEFAULT_REAUTH_MAX_AGE_SEC);
  if (
    existingProfile?.whatsappVerified === true &&
    existingProfile?.whatsappPhoneHash &&
    existingProfile.whatsappPhoneHash !== phoneHash
  ) {
    const authAgeSec = Math.floor(nowMs / 1000) - (authUser.authTimeSec || 0);
    if (authAgeSec > reauthMaxAgeSec) {
      return jsonResponse(
        {
          error: "REAUTH_REQUIRED",
          message: "لتغيير رقم الواتساب الموثّق، يرجى إعادة تأكيد تسجيل الدخول بحساب Google أولاً."
        },
        403
      );
    }
  }

  // Duplicate phone-number protection
  const existingClaim = await store.getPhoneClaim(phoneHash);
  if (existingClaim && existingClaim.data?.uid && existingClaim.data.uid !== authUser.uid) {
    return jsonResponse(
      {
        error: "PHONE_ALREADY_CLAIMED",
        message: "رقم الهاتف هذا موثّق ومرتبط بحساب آخر بالفعل."
      },
      409
    );
  }

  // Rate limiting by account, phone hash, and IP
  const cooldownMs = parseIntEnv(env, "RATE_LIMIT_COOLDOWN_MS", DEFAULT_COOLDOWN_MS);
  const perUidHour = parseIntEnv(env, "RATE_LIMIT_PER_UID_HOUR", DEFAULT_PER_UID_HOUR);
  const perPhoneHour = parseIntEnv(env, "RATE_LIMIT_PER_PHONE_HOUR", DEFAULT_PER_PHONE_HOUR);
  const perIpHour = parseIntEnv(env, "RATE_LIMIT_PER_IP_HOUR", DEFAULT_PER_IP_HOUR);

  const clientIp =
    request.headers.get("CF-Connecting-IP") ||
    request.headers.get("X-Forwarded-For")?.split(",")[0]?.trim() ||
    "unknown";
  const ipHash = await sha256Hex(`ip:${clientIp}:${env.PHONE_HASH_PEPPER}`);

  const uidLimit = await store.checkAndConsumeRateLimit(`uid_${authUser.uid}`, {
    windowMs: 3600_000,
    maxCount: perUidHour,
    minCooldownMs: cooldownMs,
    nowMs
  });
  if (!uidLimit.allowed) {
    return jsonResponse(
      {
        error: "RATE_LIMITED",
        retryAfterSec: uidLimit.retryAfterSec,
        message: `يرجى الانتظار ${uidLimit.retryAfterSec} ثانية قبل طلب رمز تحقق جديد.`
      },
      429
    );
  }

  const phoneLimit = await store.checkAndConsumeRateLimit(`phone_${phoneHash}`, {
    windowMs: 3600_000,
    maxCount: perPhoneHour,
    minCooldownMs: 0,
    nowMs
  });
  if (!phoneLimit.allowed) {
    return jsonResponse(
      {
        error: "RATE_LIMITED",
        retryAfterSec: phoneLimit.retryAfterSec,
        message: "تم تجاوز الحد المؤقت لمحاولات التحقق لهذا الرقم. حاول لاحقًا."
      },
      429
    );
  }

  const ipLimit = await store.checkAndConsumeRateLimit(`ip_${ipHash}`, {
    windowMs: 3600_000,
    maxCount: perIpHour,
    minCooldownMs: 0,
    nowMs
  });
  if (!ipLimit.allowed) {
    return jsonResponse(
      {
        error: "RATE_LIMITED",
        retryAfterSec: ipLimit.retryAfterSec,
        message: "تم تجاوز الحد المسموح للطلبات من هذا الاتصال مؤقتًا."
      },
      429
    );
  }

  const ttlMs = parseIntEnv(env, "CHALLENGE_TTL_MS", DEFAULT_TTL_MS);
  const expiresAtMs = nowMs + ttlMs;
  const challengeId = generateId("wac");
  const token = generateChallengeToken();
  const tokenHash = await hashToken(token);
  const maskedPhone = maskE164(normalized.e164);

  const oldPending = await store.listPendingChallengesForUid(authUser.uid);

  await store.createChallenge({
    challenge: {
      id: challengeId,
      uid: authUser.uid,
      tokenHash,
      phoneHash,
      e164Phone: normalized.e164,
      maskedPhone,
      countryCode: normalized.countryCode,
      status: "PENDING",
      attemptCount: 0,
      createdAtMs: nowMs,
      expiresAtMs
    },
    supersedeIds: oldPending,
    auditLog: {
      id: generateId("aud"),
      data: {
        uid: authUser.uid,
        event: "CHALLENGE_CREATED",
        countryCode: normalized.countryCode,
        maskedPhone,
        challengeId
      }
    },
    nowMs
  });

  const { waMeUrl, messagePreview } = buildOfficialWaMeUrl(env.WHATSAPP_BUSINESS_E164, token);

  return jsonResponse({
    challengeId,
    token,
    expiresAtMs,
    serverNowMs: nowMs,
    e164Phone: normalized.e164,
    normalizedPhoneMasked: maskedPhone,
    carrierHint: normalized.carrierHint,
    waMeUrl,
    businessPhoneMasked: maskE164(env.WHATSAPP_BUSINESS_E164),
    messagePreview
  });
}

async function handleCancelChallenge(request, env, deps, nowMs) {
  const authRes = await authenticateBearerUser(request, env, deps, nowMs);
  if (authRes.error) return authRes.error;
  const authUser = authRes.user;

  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResponse({ error: "BAD_REQUEST", message: "Invalid JSON body." }, 400);
  }

  const challengeId = String(body?.challengeId || "").trim();
  if (!challengeId) {
    return jsonResponse({ error: "BAD_REQUEST", message: "Missing challengeId." }, 400);
  }

  const challenge = await deps.store.getChallengeById(challengeId);
  if (!challenge || challenge.uid !== authUser.uid) {
    return jsonResponse({ error: "NOT_FOUND", message: "Challenge not found." }, 404);
  }
  if (challenge.status !== "PENDING") {
    return jsonResponse({ ok: true, status: challenge.status });
  }

  await deps.store.cancelChallenge(challenge.id, challenge.updateTime, nowMs, {
    id: generateId("aud"),
    data: {
      uid: authUser.uid,
      event: "CHALLENGE_CANCELLED",
      countryCode: challenge.countryCode || "",
      maskedPhone: challenge.maskedPhone || "***",
      challengeId: challenge.id
    }
  });

  return jsonResponse({ ok: true, status: "CANCELLED" });
}

async function handleGetChallengeStatus(request, challengeId, env, deps, nowMs) {
  const authRes = await authenticateBearerUser(request, env, deps, nowMs);
  if (authRes.error) return authRes.error;
  const authUser = authRes.user;

  if (!challengeId) {
    return jsonResponse({ error: "BAD_REQUEST", message: "Missing challengeId." }, 400);
  }

  const challenge = await deps.store.getChallengeById(challengeId);
  if (!challenge || challenge.uid !== authUser.uid) {
    return jsonResponse({ error: "NOT_FOUND", message: "Challenge not found." }, 404);
  }

  let effectiveStatus = challenge.status;
  if (effectiveStatus === "PENDING" && nowMs > challenge.expiresAtMs) {
    effectiveStatus = "EXPIRED";
  }

  return jsonResponse({
    challengeId: challenge.id,
    status: effectiveStatus,
    failureReason: challenge.failureReason || null,
    expiresAtMs: challenge.expiresAtMs,
    verifiedAtMs: challenge.verifiedAtMs || null,
    normalizedPhoneMasked: challenge.maskedPhone || "***",
    serverNowMs: nowMs
  });
}

async function handleInboundWebhook(request, env, deps, nowMs) {
  const rawBodyBuffer = await request.arrayBuffer();
  const signatureHeader = request.headers.get("X-Hub-Signature-256") || "";

  const validSig = await verifyMetaHubSignature(
    signatureHeader,
    rawBodyBuffer,
    env.META_APP_SECRET
  );
  if (!validSig) {
    return jsonResponse({ error: "INVALID_SIGNATURE" }, 401);
  }

  let payload;
  try {
    payload = JSON.parse(new TextDecoder().decode(rawBodyBuffer));
  } catch {
    return jsonResponse({ error: "INVALID_JSON" }, 400);
  }

  if (payload?.object !== "whatsapp_business_account") {
    return jsonResponse({ ok: true, ignored: "UNSUPPORTED_OBJECT" }, 200);
  }

  const store = deps.store;
  const maxAttempts = parseIntEnv(env, "MAX_CHALLENGE_ATTEMPTS", DEFAULT_MAX_ATTEMPTS);
  const expectedWabaId = String(env.META_WABA_ID || "").trim();
  const expectedPhoneNumberId = String(env.META_PHONE_NUMBER_ID || "").trim();

  const entries = Array.isArray(payload.entry) ? payload.entry : [];
  for (const entry of entries) {
    if (expectedWabaId && String(entry?.id || "") !== expectedWabaId) {
      continue;
    }
    const changes = Array.isArray(entry?.changes) ? entry.changes : [];
    for (const change of changes) {
      if (change?.field !== "messages") continue;
      const value = change?.value || {};
      const metadataPhoneId = String(value?.metadata?.phone_number_id || "");
      if (expectedPhoneNumberId && metadataPhoneId !== expectedPhoneNumberId) {
        continue;
      }

      const messages = Array.isArray(value.messages) ? value.messages : [];
      for (const msg of messages) {
        const messageId = String(msg?.id || "").trim();
        if (!messageId) continue;

        // Deduplicate & protect against Meta webhook retries / replays
        if (await store.hasWebhookEvent(messageId)) {
          continue;
        }

        if (msg?.type !== "text") {
          await store.recordWebhookEvent(messageId, "IGNORED_NON_TEXT", nowMs);
          continue;
        }

        const bodyText = msg?.text?.body || "";
        const token = extractVerificationToken(bodyText);
        if (!token) {
          await store.recordWebhookEvent(messageId, "NO_TOKEN_FOUND", nowMs);
          continue;
        }

        const tokenHash = await hashToken(token);
        const challenge = await store.findChallengeByTokenHash(tokenHash);
        if (!challenge) {
          await store.recordWebhookEvent(messageId, "CHALLENGE_NOT_FOUND", nowMs);
          continue;
        }

        // Single-use & status checks
        if (challenge.status !== "PENDING") {
          await store.recordWebhookEvent(messageId, `ALREADY_${challenge.status}`, nowMs);
          continue;
        }

        // Brute-force attempt cap
        const nextAttemptCount = (challenge.attemptCount || 0) + 1;
        if (nextAttemptCount > maxAttempts) {
          await store.recordChallengeAttemptFailure({
            challengeId: challenge.id,
            updateTime: challenge.updateTime,
            status: "FAILED",
            failureReason: "MAX_ATTEMPTS_EXCEEDED",
            attemptCount: nextAttemptCount,
            messageId,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "VERIFICATION_REJECTED_MAX_ATTEMPTS",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                challengeId: challenge.id
              }
            }
          });
          continue;
        }

        // Strict 5-minute expiration check
        if (nowMs > challenge.expiresAtMs) {
          await store.recordChallengeAttemptFailure({
            challengeId: challenge.id,
            updateTime: challenge.updateTime,
            status: "EXPIRED",
            failureReason: "EXPIRED",
            attemptCount: nextAttemptCount,
            messageId,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "VERIFICATION_REJECTED_EXPIRED",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                challengeId: challenge.id
              }
            }
          });
          continue;
        }

        // Exact normalized sender number matching
        const senderE164 = normalizeWebhookSenderE164(msg.from);
        if (!senderE164) {
          await store.recordChallengeAttemptFailure({
            challengeId: challenge.id,
            updateTime: challenge.updateTime,
            status: "PHONE_MISMATCH",
            failureReason: "INVALID_SENDER_NUMBER",
            attemptCount: nextAttemptCount,
            messageId,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "VERIFICATION_REJECTED_INVALID_SENDER",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                challengeId: challenge.id
              }
            }
          });
          continue;
        }

        const senderPhoneHash = await hashPhone(senderE164, env.PHONE_HASH_PEPPER);
        if (!timingSafeEqualAscii(senderPhoneHash, challenge.phoneHash)) {
          await store.recordChallengeAttemptFailure({
            challengeId: challenge.id,
            updateTime: challenge.updateTime,
            status: "PHONE_MISMATCH",
            failureReason: "PHONE_MISMATCH",
            attemptCount: nextAttemptCount,
            messageId,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "VERIFICATION_REJECTED_PHONE_MISMATCH",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                senderMasked: maskE164(senderE164),
                challengeId: challenge.id
              }
            }
          });
          continue;
        }

        // Duplicate phone-number protection before atomic commit
        const existingClaim = await store.getPhoneClaim(senderPhoneHash);
        if (existingClaim && existingClaim.data?.uid && existingClaim.data.uid !== challenge.uid) {
          await store.recordChallengeAttemptFailure({
            challengeId: challenge.id,
            updateTime: challenge.updateTime,
            status: "FAILED",
            failureReason: "PHONE_ALREADY_CLAIMED",
            attemptCount: nextAttemptCount,
            messageId,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "VERIFICATION_REJECTED_DUPLICATE_PHONE",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                challengeId: challenge.id
              }
            }
          });
          continue;
        }

        // Atomic single-use consumption + server-authoritative profile verification update
        // Zero outbound WhatsApp confirmation messages are sent.
        try {
          await store.commitAtomicVerification({
            challengeId: challenge.id,
            challengeUpdateTime: challenge.updateTime,
            uid: challenge.uid,
            e164Phone: challenge.e164Phone,
            phoneHash: senderPhoneHash,
            existingClaim,
            messageId,
            attemptCount: nextAttemptCount,
            nowMs,
            auditLog: {
              id: generateId("aud"),
              data: {
                uid: challenge.uid,
                event: "WHATSAPP_VERIFIED",
                countryCode: challenge.countryCode || "",
                maskedPhone: challenge.maskedPhone || "***",
                challengeId: challenge.id
              }
            }
          });
        } catch (err) {
          if (err?.code === "PRECONDITION_FAILED") {
            await store.recordWebhookEvent(messageId, "CONCURRENT_PRECONDITION_CONFLICT", nowMs);
          } else {
            throw err;
          }
        }
      }
    }
  }

  return jsonResponse({ ok: true }, 200);
}
