// In-memory store faithfully modeling Firestore preconditions & atomic :commit semantics for unit testing.

export class InMemoryFirestoreStore {
  constructor() {
    this.users = new Map();
    this.phoneClaims = new Map();
    this.challenges = new Map();
    this.webhookEvents = new Map();
    this.rateLimits = new Map();
    this.auditLogs = [];
    this.seq = 1;
  }

  nextUpdateTime() {
    this.seq += 1;
    return `ut_${this.seq}`;
  }

  seedUser(uid, data) {
    this.users.set(uid, { ...data });
  }

  async getUser(uid) {
    const u = this.users.get(uid);
    return u ? { ...u } : null;
  }

  async getPhoneClaim(phoneHash) {
    const c = this.phoneClaims.get(phoneHash);
    return c ? { id: phoneHash, updateTime: c.updateTime, data: { ...c.data } } : null;
  }

  async getChallengeById(challengeId) {
    const c = this.challenges.get(challengeId);
    return c ? { ...c } : null;
  }

  async findChallengeByTokenHash(tokenHash) {
    for (const c of this.challenges.values()) {
      if (c.tokenHash === tokenHash) return { ...c };
    }
    return null;
  }

  async listPendingChallengesForUid(uid) {
    const list = [];
    for (const c of this.challenges.values()) {
      if (c.uid === uid && c.status === "PENDING") {
        list.push({ ...c });
      }
    }
    return list;
  }

  async checkAndConsumeRateLimit(bucketKey, { windowMs, maxCount, minCooldownMs, nowMs }) {
    const data = this.rateLimits.get(bucketKey) || null;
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
    this.rateLimits.set(bucketKey, {
      count: nextCount,
      windowStartMs: nextWindowStart,
      lastRequestAtMs: nowMs
    });
    return { allowed: true };
  }

  async createChallenge({ challenge, supersedeIds = [], auditLog, nowMs }) {
    for (const old of supersedeIds) {
      const existing = this.challenges.get(old.id);
      if (existing) {
        this.challenges.set(old.id, {
          ...existing,
          status: "SUPERSEDED",
          updatedAt: nowMs,
          updateTime: this.nextUpdateTime()
        });
      }
    }
    this.challenges.set(challenge.id, {
      ...challenge,
      updateTime: this.nextUpdateTime(),
      updatedAt: nowMs
    });
    if (auditLog) {
      this.auditLogs.push({ id: auditLog.id, ...auditLog.data, createdAt: nowMs });
    }
  }

  async cancelChallenge(challengeId, updateTime, nowMs, auditLog) {
    const current = this.challenges.get(challengeId);
    if (!current || current.updateTime !== updateTime) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }
    this.challenges.set(challengeId, {
      ...current,
      status: "CANCELLED",
      failureReason: "USER_CANCELLED",
      updatedAt: nowMs,
      updateTime: this.nextUpdateTime()
    });
    if (auditLog) {
      this.auditLogs.push({ id: auditLog.id, ...auditLog.data, createdAt: nowMs });
    }
  }

  async hasWebhookEvent(messageId) {
    return this.webhookEvents.has(messageId);
  }

  async recordWebhookEvent(messageId, outcome, nowMs) {
    if (this.webhookEvents.has(messageId)) return false;
    this.webhookEvents.set(messageId, { messageId, outcome, processedAt: nowMs });
    return true;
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
    const current = this.challenges.get(challengeId);
    if (!current || current.updateTime !== updateTime || this.webhookEvents.has(messageId)) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }
    this.challenges.set(challengeId, {
      ...current,
      status,
      failureReason,
      attemptCount,
      updatedAt: nowMs,
      updateTime: this.nextUpdateTime()
    });
    this.webhookEvents.set(messageId, { messageId, outcome: failureReason, processedAt: nowMs });
    if (auditLog) {
      this.auditLogs.push({ id: auditLog.id, ...auditLog.data, createdAt: nowMs });
    }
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
    const current = this.challenges.get(challengeId);
    if (!current || current.updateTime !== challengeUpdateTime) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }
    if (this.webhookEvents.has(messageId)) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }
    const storedClaim = this.phoneClaims.get(phoneHash) || null;
    if (existingClaim) {
      if (!storedClaim || storedClaim.updateTime !== existingClaim.updateTime) {
        const err = new Error("FIRESTORE_PRECONDITION_FAILED");
        err.code = "PRECONDITION_FAILED";
        throw err;
      }
    } else if (storedClaim) {
      const err = new Error("FIRESTORE_PRECONDITION_FAILED");
      err.code = "PRECONDITION_FAILED";
      throw err;
    }

    this.challenges.set(challengeId, {
      ...current,
      status: "VERIFIED",
      attemptCount,
      verifiedAtMs: nowMs,
      consumedAt: nowMs,
      updatedAt: nowMs,
      updateTime: this.nextUpdateTime()
    });
    this.phoneClaims.set(phoneHash, {
      updateTime: this.nextUpdateTime(),
      data: { uid, method: "egy_cloud_whatsapp", verifiedAt: nowMs, updatedAt: nowMs }
    });
    this.webhookEvents.set(messageId, { messageId, outcome: "VERIFIED", processedAt: nowMs });

    const prevUser = this.users.get(uid) || {};
    this.users.set(uid, {
      ...prevUser,
      whatsappVerified: true,
      whatsappPhoneNumber: e164Phone,
      whatsappPhoneHash: phoneHash,
      whatsappVerifiedAt: nowMs,
      verificationMethod: "egy_cloud_whatsapp",
      updatedAt: nowMs
    });

    if (auditLog) {
      this.auditLogs.push({ id: auditLog.id, ...auditLog.data, createdAt: nowMs });
    }
  }
}
