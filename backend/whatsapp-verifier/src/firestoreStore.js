// Firestore REST API v1 store targeting Etafaqna's single named Firestore database.
// Uses Google Service Account OAuth2 JWT assertions (no Firebase Blaze / Cloud Functions required).

function uint8ToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function jsonToBase64Url(obj) {
  return uint8ToBase64Url(new TextEncoder().encode(JSON.stringify(obj)));
}

function pemToArrayBuffer(pem) {
  const clean = String(pem || "")
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function toFirestoreValue(val) {
  if (val === null || val === undefined) return { nullValue: null };
  if (val instanceof Date) return { timestampValue: val.toISOString() };
  if (typeof val === "boolean") return { booleanValue: val };
  if (typeof val === "number") {
    return Number.isInteger(val) ? { integerValue: String(val) } : { doubleValue: val };
  }
  if (typeof val === "string") return { stringValue: val };
  if (Array.isArray(val)) {
    return { arrayValue: { values: val.map((item) => toFirestoreValue(item)) } };
  }
  if (typeof val === "object") {
    const fields = {};
    for (const [k, v] of Object.entries(val)) {
      if (v !== undefined) fields[k] = toFirestoreValue(v);
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(val) };
}

function toFirestoreFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj)) {
    if (v !== undefined) fields[k] = toFirestoreValue(v);
  }
  return fields;
}

function fromFirestoreValue(v) {
  if (!v || typeof v !== "object") return null;
  if ("stringValue" in v) return v.stringValue;
  if ("booleanValue" in v) return v.booleanValue;
  if ("integerValue" in v) return parseInt(v.integerValue, 10);
  if ("doubleValue" in v) return v.doubleValue;
  if ("timestampValue" in v) return Date.parse(v.timestampValue);
  if ("nullValue" in v) return null;
  if ("arrayValue" in v) return (v.arrayValue.values || []).map(fromFirestoreValue);
  if ("mapValue" in v) return fromFirestoreFields(v.mapValue.fields || {});
  return null;
}

function fromFirestoreFields(fields) {
  const out = {};
  for (const [k, v] of Object.entries(fields || {})) {
    out[k] = fromFirestoreValue(v);
  }
  return out;
}

function extractDocId(docName) {
  const parts = String(docName || "").split("/");
  return parts[parts.length - 1] || "";
}

export class FirestoreRestStore {
  constructor({ projectId, databaseId, clientEmail, privateKey, fetchImpl = fetch }) {
    this.projectId = projectId;
    this.databaseId = databaseId;
    this.clientEmail = clientEmail;
    this.privateKey = privateKey;
    this.fetchImpl = fetchImpl;
    this.cachedAccessToken = null;
    this.tokenExpiresAtMs = 0;
    this.cachedKey = null;
  }

  get docsRoot() {
    return `projects/${this.projectId}/databases/${this.databaseId}/documents`;
  }

  get baseUrl() {
    return `https://firestore.googleapis.com/v1/${this.docsRoot}`;
  }

  async getAccessToken(nowMs = Date.now()) {
    if (this.cachedAccessToken && nowMs < this.tokenExpiresAtMs - 30_000) {
      return this.cachedAccessToken;
    }
    if (!this.cachedKey) {
      this.cachedKey = await globalThis.crypto.subtle.importKey(
        "pkcs8",
        pemToArrayBuffer(this.privateKey),
        { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
        false,
        ["sign"]
      );
    }
    const iat = Math.floor(nowMs / 1000);
    const exp = iat + 3600;
    const header = jsonToBase64Url({ alg: "RS256", typ: "JWT" });
    const claimSet = jsonToBase64Url({
      iss: this.clientEmail,
      scope: "https://www.googleapis.com/auth/datastore",
      aud: "https://oauth2.googleapis.com/token",
      iat,
      exp
    });
    const signingInput = `${header}.${claimSet}`;
    const sig = await globalThis.crypto.subtle.sign(
      "RSASSA-PKCS1-v1_5",
      this.cachedKey,
      new TextEncoder().encode(signingInput)
    );
    const jwt = `${signingInput}.${uint8ToBase64Url(new Uint8Array(sig))}`;

    const body = new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt
    });
    const resp = await this.fetchImpl("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: body.toString()
    });
    if (!resp.ok) {
      throw new Error(`Google OAuth token exchange failed (${resp.status})`);
    }
    const tokenJson = await resp.json();
    this.cachedAccessToken = tokenJson.access_token;
    this.tokenExpiresAtMs = nowMs + (tokenJson.expires_in || 3600) * 1000;
    return this.cachedAccessToken;
  }

  async authedFetch(url, options = {}) {
    const token = await this.getAccessToken();
    return this.fetchImpl(url, {
      ...options,
      headers: {
        ...(options.headers || {}),
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json"
      }
    });
  }

  async getDoc(path) {
    const resp = await this.authedFetch(`${this.baseUrl}/${path}`, { method: "GET" });
    if (resp.status === 404) return null;
    if (!resp.ok) {
      throw new Error(`Firestore GET ${path} failed (${resp.status})`);
    }
    const doc = await resp.json();
    return {
      id: extractDocId(doc.name),
      updateTime: doc.updateTime,
      data: fromFirestoreFields(doc.fields)
    };
  }

  async commit(writes) {
    const resp = await this.authedFetch(`${this.baseUrl}:commit`, {
      method: "POST",
      body: JSON.stringify({ writes })
    });
    if (resp.status === 400 || resp.status === 409) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }
    if (!resp.ok) {
      throw new Error(`Firestore commit failed (${resp.status})`);
    }
    return resp.json();
  }

  async getUser(uid) {
    const doc = await this.getDoc(`users/${uid}`);
    return doc ? doc.data : null;
  }

  async getPhoneClaim(phoneHash) {
    return this.getDoc(`phoneClaims/${phoneHash}`);
  }

  async getChallengeById(challengeId) {
    const doc = await this.getDoc(`whatsappChallenges/${challengeId}`);
    return doc ? { id: doc.id, updateTime: doc.updateTime, ...doc.data } : null;
  }

  async findChallengeByTokenHash(tokenHash) {
    const resp = await this.authedFetch(`${this.baseUrl}:runQuery`, {
      method: "POST",
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId: "whatsappChallenges" }],
          where: {
            fieldFilter: {
              field: { fieldPath: "tokenHash" },
              op: "EQUAL",
              value: { stringValue: tokenHash }
            }
          },
          limit: 1
        }
      })
    });
    if (!resp.ok) {
      throw new Error(`Firestore query failed (${resp.status})`);
    }
    const rows = await resp.json();
    const hit = rows.find((r) => r.document);
    if (!hit) return null;
    return {
      id: extractDocId(hit.document.name),
      updateTime: hit.document.updateTime,
      ...fromFirestoreFields(hit.document.fields)
    };
  }

  async listPendingChallengesForUid(uid) {
    const resp = await this.authedFetch(`${this.baseUrl}:runQuery`, {
      method: "POST",
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId: "whatsappChallenges" }],
          where: {
            compositeFilter: {
              op: "AND",
              filters: [
                {
                  fieldFilter: {
                    field: { fieldPath: "uid" },
                    op: "EQUAL",
                    value: { stringValue: uid }
                  }
                },
                {
                  fieldFilter: {
                    field: { fieldPath: "status" },
                    op: "EQUAL",
                    value: { stringValue: "PENDING" }
                  }
                }
              ]
            }
          },
          limit: 10
        }
      })
    });
    if (!resp.ok) return [];
    const rows = await resp.json();
    return rows
      .filter((r) => r.document)
      .map((r) => ({
        id: extractDocId(r.document.name),
        updateTime: r.document.updateTime,
        ...fromFirestoreFields(r.document.fields)
      }));
  }

  async checkAndConsumeRateLimit(bucketKey, { windowMs, maxCount, minCooldownMs, nowMs }) {
    const existing = await this.getDoc(`rateLimits/${bucketKey}`);
    const data = existing?.data || null;
    if (data && nowMs - (data.lastRequestAtMs || 0) < minCooldownMs) {
      return {
        allowed: false,
        reason: "COOLDOWN",
        retryAfterSec: Math.ceil((minCooldownMs - (nowMs - data.lastRequestAtMs)) / 1000)
      };
    }
    const inWindow = data && nowMs - (data.windowStartMs || 0) < windowMs;
    const nextCount = inWindow ? (data.count || 0) + 1 : 1;
    const nextWindowStart = inWindow ? data.windowStartMs : nowMs;
    if (nextCount > maxCount) {
      return {
        allowed: false,
        reason: "RATE_LIMIT",
        retryAfterSec: Math.max(1, Math.ceil((nextWindowStart + windowMs - nowMs) / 1000))
      };
    }
    await this.commit([
      {
        update: {
          name: `${this.docsRoot}/rateLimits/${bucketKey}`,
          fields: toFirestoreFields({
            count: nextCount,
            windowStartMs: nextWindowStart,
            lastRequestAtMs: nowMs,
            updatedAt: new Date(nowMs)
          })
        }
      }
    ]);
    return { allowed: true };
  }

  async createChallenge({ challenge, supersedeIds = [], auditLog, nowMs }) {
    const writes = [];
    for (const old of supersedeIds) {
      writes.push({
        update: {
          name: `${this.docsRoot}/whatsappChallenges/${old.id}`,
          fields: toFirestoreFields({
            status: "SUPERSEDED",
            updatedAt: new Date(nowMs)
          })
        },
        updateMask: { fieldPaths: ["status", "updatedAt"] }
      });
    }
    writes.push({
      update: {
        name: `${this.docsRoot}/whatsappChallenges/${challenge.id}`,
        fields: toFirestoreFields({
          uid: challenge.uid,
          tokenHash: challenge.tokenHash,
          phoneHash: challenge.phoneHash,
          e164Phone: challenge.e164Phone,
          maskedPhone: challenge.maskedPhone,
          countryCode: challenge.countryCode,
          status: challenge.status,
          attemptCount: challenge.attemptCount,
          createdAtMs: challenge.createdAtMs,
          expiresAtMs: challenge.expiresAtMs,
          createdAt: new Date(challenge.createdAtMs),
          updatedAt: new Date(nowMs)
        })
      },
      currentDocument: { exists: false }
    });
    if (auditLog) {
      writes.push({
        update: {
          name: `${this.docsRoot}/whatsappVerificationAudit/${auditLog.id}`,
          fields: toFirestoreFields({
            ...auditLog.data,
            createdAt: new Date(nowMs)
          })
        },
        currentDocument: { exists: false }
      });
    }
    await this.commit(writes);
  }

  async cancelChallenge(challengeId, updateTime, nowMs, auditLog) {
    const writes = [
      {
        update: {
          name: `${this.docsRoot}/whatsappChallenges/${challengeId}`,
          fields: toFirestoreFields({
            status: "CANCELLED",
            failureReason: "USER_CANCELLED",
            updatedAt: new Date(nowMs)
          })
        },
        updateMask: { fieldPaths: ["status", "failureReason", "updatedAt"] },
        currentDocument: { updateTime }
      }
    ];
    if (auditLog) {
      writes.push({
        update: {
          name: `${this.docsRoot}/whatsappVerificationAudit/${auditLog.id}`,
          fields: toFirestoreFields({
            ...auditLog.data,
            createdAt: new Date(nowMs)
          })
        }
      });
    }
    await this.commit(writes);
  }

  async hasWebhookEvent(messageId) {
    const doc = await this.getDoc(`whatsappWebhookEvents/${encodeURIComponent(messageId)}`);
    return doc !== null;
  }

  async recordWebhookEvent(messageId, outcome, nowMs) {
    try {
      await this.commit([
        {
          update: {
            name: `${this.docsRoot}/whatsappWebhookEvents/${encodeURIComponent(messageId)}`,
            fields: toFirestoreFields({
              messageId,
              outcome,
              processedAt: new Date(nowMs)
            })
          },
          currentDocument: { exists: false }
        }
      ]);
      return true;
    } catch (e) {
      if (e.code === "PRECONDITION_FAILED") return false;
      throw e;
    }
  }

  async recordChallengeAttemptFailure({
    challengeId,
    updateTime,
    status,
    failureReason,
    attemptCount,
    messageId,
    nowMs,
    auditLog
  }) {
    const writes = [
      {
        update: {
          name: `${this.docsRoot}/whatsappChallenges/${challengeId}`,
          fields: toFirestoreFields({
            status,
            failureReason,
            attemptCount,
            updatedAt: new Date(nowMs)
          })
        },
        updateMask: { fieldPaths: ["status", "failureReason", "attemptCount", "updatedAt"] },
        currentDocument: { updateTime }
      },
      {
        update: {
          name: `${this.docsRoot}/whatsappWebhookEvents/${encodeURIComponent(messageId)}`,
          fields: toFirestoreFields({
            messageId,
            outcome: failureReason,
            processedAt: new Date(nowMs)
          })
        },
        currentDocument: { exists: false }
      }
    ];
    if (auditLog) {
      writes.push({
        update: {
          name: `${this.docsRoot}/whatsappVerificationAudit/${auditLog.id}`,
          fields: toFirestoreFields({
            ...auditLog.data,
            createdAt: new Date(nowMs)
          })
        }
      });
    }
    await this.commit(writes);
  }

  async commitAtomicVerification({
    challengeId,
    challengeUpdateTime,
    uid,
    e164Phone,
    phoneHash,
    existingClaim,
    messageId,
    attemptCount,
    nowMs,
    auditLog
  }) {
    const claimPrecondition = existingClaim
      ? { updateTime: existingClaim.updateTime }
      : { exists: false };

    const writes = [
      {
        update: {
          name: `${this.docsRoot}/whatsappChallenges/${challengeId}`,
          fields: toFirestoreFields({
            status: "VERIFIED",
            attemptCount,
            verifiedAtMs: nowMs,
            consumedAt: new Date(nowMs),
            updatedAt: new Date(nowMs)
          })
        },
        updateMask: {
          fieldPaths: ["status", "attemptCount", "verifiedAtMs", "consumedAt", "updatedAt"]
        },
        currentDocument: { updateTime: challengeUpdateTime }
      },
      {
        update: {
          name: `${this.docsRoot}/phoneClaims/${phoneHash}`,
          fields: toFirestoreFields({
            uid,
            method: "egy_cloud_whatsapp",
            verifiedAt: new Date(nowMs),
            updatedAt: new Date(nowMs)
          })
        },
        currentDocument: claimPrecondition
      },
      {
        update: {
          name: `${this.docsRoot}/whatsappWebhookEvents/${encodeURIComponent(messageId)}`,
          fields: toFirestoreFields({
            messageId,
            outcome: "VERIFIED",
            processedAt: new Date(nowMs)
          })
        },
        currentDocument: { exists: false }
      },
      {
        update: {
          name: `${this.docsRoot}/users/${uid}`,
          fields: toFirestoreFields({
            whatsappVerified: true,
            whatsappPhoneNumber: e164Phone,
            whatsappPhoneHash: phoneHash,
            whatsappVerifiedAt: new Date(nowMs),
            verificationMethod: "egy_cloud_whatsapp",
            updatedAt: new Date(nowMs)
          })
        },
        updateMask: {
          fieldPaths: [
            "whatsappVerified",
            "whatsappPhoneNumber",
            "whatsappPhoneHash",
            "whatsappVerifiedAt",
            "verificationMethod",
            "updatedAt"
          ]
        }
      }
    ];

    if (auditLog) {
      writes.push({
        update: {
          name: `${this.docsRoot}/whatsappVerificationAudit/${auditLog.id}`,
          fields: toFirestoreFields({
            ...auditLog.data,
            createdAt: new Date(nowMs)
          })
        }
      });
    }

    await this.commit(writes);
  }
}
