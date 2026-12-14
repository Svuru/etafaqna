import {
  toBase64Url,
  constantTimeEqualStr,
  computeCanonicalSnapshotHashV3,
  generateAuthenticityRefCode,
  sha256Hex
} from "./crypto.js";

function mergePdfHistory(prevHistory, incomingHistory, singlePdfHash) {
  const seen = new Set();
  const list = [];
  const candidates = [
    ...(Array.isArray(prevHistory) ? prevHistory : []),
    ...(Array.isArray(incomingHistory) ? incomingHistory : []),
    ...(singlePdfHash ? [singlePdfHash] : [])
  ];
  for (const h of candidates) {
    const clean = String(h || "").trim().toLowerCase();
    if (/^[a-f0-9]{64}$/.test(clean) && !seen.has(clean)) {
      seen.add(clean);
      list.push(clean);
    }
  }
  return list.slice(-10);
}

const CONTRACT_STRONG_AUTH_METHODS = ["WEBAUTHN_PASSKEY", "SERVER_TOTP"];

const STRICT_BOUND_GRANT_ACTIONS = new Set([
  "CONTRACT_APPROVE",
  "CONTRACT_SIGN",
  "QR_CONSUME",
  "CREDENTIAL_MANAGE"
]);

function validateStrongAuthGrantConsumption(
  grant,
  {
    grantId,
    uid,
    action,
    targetId,
    contractVersion = null,
    snapshotHash = null,
    sessionId = null,
    challengeHash = null,
    nowMs,
    allowedMethods = null
  }
) {
  if (!grantId) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
  if (!grant || !constantTimeEqualStr(grant.uid, uid)) {
    throw new Error("STRONG_AUTH_GRANT_INVALID_OR_FORBIDDEN");
  }
  if (grant.usedAtMs) {
    throw new Error("STRONG_AUTH_GRANT_ALREADY_USED");
  }
  if (nowMs > Number(grant.expiresAtMs || 0)) {
    throw new Error("STRONG_AUTH_GRANT_EXPIRED");
  }
  if (Array.isArray(allowedMethods) && !allowedMethods.includes(grant.authMethod)) {
    throw new Error("STRONG_AUTH_METHOD_NOT_ALLOWED");
  }
  if (STRICT_BOUND_GRANT_ACTIONS.has(action)) {
    if (!grant.boundAction || grant.boundAction !== action) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  } else if (grant.boundAction && grant.boundAction !== action) {
    throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
  }

  if (action === "CONTRACT_APPROVE" || action === "CONTRACT_SIGN") {
    if (
      !grant.boundTargetId ||
      grant.boundTargetId !== (targetId || "") ||
      grant.boundContractVersion === null ||
      grant.boundContractVersion === undefined ||
      contractVersion === null ||
      contractVersion === undefined ||
      Number(grant.boundContractVersion) !== Number(contractVersion) ||
      !grant.boundSnapshotHash ||
      !snapshotHash ||
      !constantTimeEqualStr(String(grant.boundSnapshotHash).toLowerCase(), String(snapshotHash).toLowerCase())
    ) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  } else if (action === "QR_CONSUME") {
    if (
      !grant.boundChallengeHash ||
      !challengeHash ||
      !constantTimeEqualStr(String(grant.boundChallengeHash).toLowerCase(), String(challengeHash).toLowerCase())
    ) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
    if (grant.boundTargetId && grant.boundTargetId !== (targetId || "")) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  } else if (
    (STRICT_BOUND_GRANT_ACTIONS.has(action) && targetId && (!grant.boundTargetId || grant.boundTargetId !== targetId)) ||
    (grant.boundTargetId && grant.boundTargetId !== (targetId || ""))
  ) {
    throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
  }

  if (grant.boundContractVersion !== null && grant.boundContractVersion !== undefined) {
    if (
      contractVersion === null ||
      contractVersion === undefined ||
      Number(grant.boundContractVersion) !== Number(contractVersion)
    ) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  }
  if (grant.boundSnapshotHash) {
    if (
      !snapshotHash ||
      !constantTimeEqualStr(String(grant.boundSnapshotHash).toLowerCase(), String(snapshotHash).toLowerCase())
    ) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  }
  if (grant.boundSessionId) {
    if (!sessionId || !constantTimeEqualStr(grant.boundSessionId, sessionId)) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  }
  if (grant.boundChallengeHash) {
    if (
      !challengeHash ||
      !constantTimeEqualStr(String(grant.boundChallengeHash).toLowerCase(), String(challengeHash).toLowerCase())
    ) {
      throw new Error("STRONG_AUTH_GRANT_SCOPE_MISMATCH");
    }
  }
}

function isSignatureValidForVersionAndHash(sig, version, authoritativeHash) {
  if (!sig || sig.acceptedTerms !== true) return false;
  if (!constantTimeEqualStr(sig.contractHashAtSigning, authoritativeHash)) return false;
  if (sig.contractVersion !== undefined && sig.contractVersion !== null && Number(sig.contractVersion) !== Number(version)) {
    return false;
  }
  return true;
}

function sigDocIdForVersion(uid, version) {
  const v = Math.max(1, Number(version || 1));
  return v <= 1 ? uid : `${uid}_v${v}`;
}

function assertNoActiveRecoveryHold(profile, nowMs) {
  const holdUntil = Number(profile?.recoveryHoldUntilMs || 0);
  if (holdUntil > nowMs) {
    throw new Error("RECOVERY_HOLD_ACTIVE_CANNOT_SIGN");
  }
}

function currentSecurityEpoch(profile) {
  if (!profile || profile.securityEpoch === undefined || profile.securityEpoch === null) return 0;
  const epoch = Number(profile.securityEpoch);
  if (!Number.isSafeInteger(epoch) || epoch < 0) throw new Error("SECURITY_EPOCH_INVALID");
  return epoch;
}

function currentFactorVersion(profile) {
  if (!profile || profile.securityFactorVersion === undefined || profile.securityFactorVersion === null) return 0;
  const version = Number(profile.securityFactorVersion);
  if (!Number.isSafeInteger(version) || version < 0) throw new Error("SECURITY_FACTOR_VERSION_INVALID");
  return version;
}

function requireCurrentSecurityEpoch(record, profile) {
  const storedEpoch = record?.securityEpoch === undefined || record?.securityEpoch === null
    ? 0 : Number(record.securityEpoch);
  if (!Number.isSafeInteger(storedEpoch) || storedEpoch !== currentSecurityEpoch(profile)) {
    throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
  }
}

function makeIssuedGrantRecord(uid, grantId, binding, nowMs, authMethod, securityEpoch = 0) {
  if (!grantId || !uid || !binding || !["SERVER_TOTP", "RECOVERY_CODE"].includes(authMethod)) {
    throw new Error("AUTH_GRANT_INVALID");
  }
  return {
    grantId, uid, authMethod, credentialId: null, securityEpoch,
    boundAction: binding.boundAction || null,
    boundTargetId: binding.boundTargetId || null,
    boundContractVersion: binding.boundContractVersion ?? null,
    boundSnapshotHash: binding.boundSnapshotHash ? String(binding.boundSnapshotHash).toLowerCase() : null,
    boundSessionId: binding.boundSessionId || null,
    boundChallengeHash: binding.boundChallengeHash ? String(binding.boundChallengeHash).toLowerCase() : null,
    createdAtMs: nowMs, expiresAtMs: nowMs + 300_000,
    usedAtMs: null, usedAction: null, usedTargetId: null
  };
}

// Invite possession, not knowledge of a contract id, authorizes a join.
// The invite document is client-created, so every relationship is checked
// against the authoritative contract before the Worker grants membership.
function validateInviteForJoin(invite, contract, inviteCode, uid, principal) {
  if (
    !invite || !contract ||
    typeof invite.contractId !== "string" ||
    !/^[A-Za-z0-9_-]{1,128}$/.test(invite.contractId) ||
    !constantTimeEqualStr(String(contract.inviteCode || ""), inviteCode) ||
    !constantTimeEqualStr(String(invite.creatorId || ""), String(contract.creatorId || "")) ||
    !contract.creatorId || !Array.isArray(contract.memberUids) ||
    !contract.memberUids.includes(contract.creatorId)
  ) throw new Error("INVITE_INVALID_OR_UNAVAILABLE");

  // Only trusted, verified identity claims from the authenticated Firebase ID
  // token can satisfy a recipient-bound invitation. Do not disclose whether
  // a code exists or which recipient was expected on rejection.
  const contact = typeof invite.invitedContact === "string" ? invite.invitedContact.trim() : "";
  const contractContact = typeof contract.invitedPartyContact === "string"
    ? contract.invitedPartyContact.trim() : "";
  const channel = invite.inviteChannel;
  let recipientMatches = false;
  // The target stored on the parent agreement and the invite must agree.
  // In particular, changing only a targeted invite to a bearer LINK must not
  // bypass the recipient shown on the agreement. A non-atomic client edit may
  // temporarily make them differ; that interval deliberately fails closed.
  if (channel === "LINK" && !contact && !contractContact) {
    recipientMatches = true;
  } else if (channel === "EMAIL" && principal?.emailVerified === true && typeof principal.email === "string") {
    const email = principal.email.trim().toLowerCase();
    const expected = contact.toLowerCase();
    recipientMatches = Boolean(expected && expected.includes("@") && !/\s/.test(expected) &&
      contractContact.toLowerCase() === expected && email === expected);
  } else if (channel === "PHONE" && typeof principal?.phoneNumber === "string") {
    const phone = principal.phoneNumber.trim();
    recipientMatches = /^\+[1-9]\d{6,14}$/.test(contact) && contractContact === contact && phone === contact;
  }
  if (!recipientMatches) throw new Error("INVITE_INVALID_OR_UNAVAILABLE");

  // A replay by an existing member is safe after an uncertain commit; the
  // invite must still be bound to the same contract and creator.
  if (contract.memberUids.includes(uid)) {
    return { contractId: invite.contractId, alreadyMember: true };
  }
  if (
    invite.status !== "OPEN" ||
    !["DRAFT", "PENDING_APPROVALS"].includes(contract.status) ||
    contract.memberUids.length !== 1
  ) throw new Error("INVITE_INVALID_OR_UNAVAILABLE");
  return { contractId: invite.contractId, alreadyMember: false };
}

// =========================================================================
// 1. In-Memory Store (for deterministic unit/security tests & local dev opt-in)
// =========================================================================

export function createMemorySecureIdBackendStore({
  contractsSeed = {},
  invitesSeed = {},
  usersSeed = {},
  approvalsSeed = {},
  signaturesSeed = {}
} = {}) {
  const webauthnChallenges = new Map();
  const credentials = new Map();
  const qrChallenges = new Map();
  const authenticity = new Map();
  const totpState = new Map();
  const recoveryState = new Map();
  const rateLimits = new Map();
  const strongAuthGrants = new Map();
  const contracts = new Map(Object.entries(contractsSeed));
  const invites = new Map(Object.entries(invitesSeed));
  const users = new Map(Object.entries(usersSeed));
  const approvals = new Map(Object.entries(approvalsSeed)); // key: `${contractId}/${approvalId}`
  const signatures = new Map(Object.entries(signaturesSeed)); // key: `${contractId}/${uid}`
  const auditLogs = new Map(); // key: `${contractId}/${logId}`
  const trustedSecurityAudit = new Map(); // key: `${uid}/${auditId}`

  function peekStrongAuthGrantInMemory(params) {
    if (!params.grantId) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
    const grant = strongAuthGrants.get(params.grantId);
    validateStrongAuthGrantConsumption(grant, params);
    requireCurrentSecurityEpoch(grant, users.get(params.uid));
    return grant;
  }

  function consumeStrongAuthGrantInMemory(params) {
    if (!params.grantId) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
    const grant = strongAuthGrants.get(params.grantId);
    validateStrongAuthGrantConsumption(grant, params);
    requireCurrentSecurityEpoch(grant, users.get(params.uid));
    const updatedGrant = {
      ...grant,
      usedAtMs: params.nowMs,
      usedAction: params.action,
      usedTargetId: params.targetId || null,
      usedContractVersion: params.contractVersion ?? null,
      usedSnapshotHash: params.snapshotHash || null,
      usedSessionId: params.sessionId || null,
      usedChallengeHash: params.challengeHash || null
    };
    strongAuthGrants.set(params.grantId, updatedGrant);
    return updatedGrant;
  }

  return {
    isPersistent: false,

    async getSecurityEpoch(uid) {
      return currentSecurityEpoch(users.get(uid));
    },
    async getSecurityState(uid) {
      const profile = users.get(uid);
      return { securityEpoch: currentSecurityEpoch(profile), factorVersion: currentFactorVersion(profile) };
    },

    async peekStrongAuthGrant(params) {
      return peekStrongAuthGrantInMemory(params);
    },
    async consumeStrongAuthGrant(params) {
      return consumeStrongAuthGrantInMemory(params);
    },

    // Single-use server-minted Strong-Auth Grants
    async createStrongAuthGrant({
      grantId,
      uid,
      authMethod,
      credentialId = null,
      boundAction = null,
      boundTargetId = null,
      boundContractVersion = null,
      boundSnapshotHash = null,
      boundSessionId = null,
      boundChallengeHash = null,
      expectedSecurityEpoch = null,
      nowMs,
      ttlMs = 300_000
    }) {
      if (strongAuthGrants.has(grantId)) throw new Error("STRONG_AUTH_GRANT_EXISTS");
      const securityEpoch = currentSecurityEpoch(users.get(uid));
      if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) {
        throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      }
      if (expectedSecurityEpoch !== null && authMethod === "WEBAUTHN_PASSKEY") {
        const credential = credentials.get(credentialId);
        if (!credential?.active || credential.uid !== uid) throw new Error("UNKNOWN_OR_REVOKED_CREDENTIAL");
        requireCurrentSecurityEpoch(credential, users.get(uid));
      }
      const record = {
        grantId,
        uid,
        securityEpoch,
        authMethod,
        credentialId,
        boundAction: boundAction || null,
        boundTargetId: boundTargetId || null,
        boundContractVersion: boundContractVersion ?? null,
        boundSnapshotHash: boundSnapshotHash ? String(boundSnapshotHash).toLowerCase() : null,
        boundSessionId: boundSessionId || null,
        boundChallengeHash: boundChallengeHash ? String(boundChallengeHash).toLowerCase() : null,
        createdAtMs: nowMs,
        expiresAtMs: nowMs + ttlMs,
        usedAtMs: null,
        usedAction: null,
        usedTargetId: null
      };
      strongAuthGrants.set(grantId, record);
      return record;
    },

    // WebAuthn Challenges & Credentials
    async saveWebAuthnChallenge(challengeId, record) {
      if (webauthnChallenges.has(challengeId)) {
        throw new Error("CHALLENGE_ALREADY_EXISTS");
      }
      webauthnChallenges.set(challengeId, record);
    },
    async consumeWebAuthnChallenge(challengeId) {
      const rec = webauthnChallenges.get(challengeId);
      if (!rec) return null;
      webauthnChallenges.delete(challengeId);
      return rec;
    },
    async listUserCredentials(uid, includeRevoked = false) {
      const profile = users.get(uid);
      return Array.from(credentials.values()).filter((c) => c.uid === uid).map((credential) => {
        try { requireCurrentSecurityEpoch(credential, profile); return credential; }
        catch { return { ...credential, active: false }; }
      }).filter((credential) => includeRevoked || credential.active);
    },
    async getCredential(credentialId) {
      const credential = credentials.get(credentialId) || null;
      if (!credential) return null;
      try { requireCurrentSecurityEpoch(credential, users.get(credential.uid)); return credential; }
      catch { return { ...credential, active: false }; }
    },
    async saveCredential(record, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const profile = users.get(record.uid);
      const securityEpoch = currentSecurityEpoch(profile);
      const factorVersion = currentFactorVersion(profile);
      if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) {
        throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      }
      if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
      const existing = credentials.get(record.credentialId);
      if (existing && !constantTimeEqualStr(existing.uid, record.uid)) {
        throw new Error("CREDENTIAL_OWNERSHIP_CONFLICT");
      }
      credentials.set(record.credentialId, { ...record, securityEpoch });
      users.set(record.uid, { ...(profile || { userId: record.uid }), securityFactorVersion: factorVersion + 1 });
    },
    async updateCredentialUsage(credentialId, uidOrSignCount, maybeSignCount, maybeLastUsedAtMs) {
      const uid = typeof uidOrSignCount === "string" ? uidOrSignCount : null;
      const signCount = uid !== null ? maybeSignCount : uidOrSignCount;
      const lastUsedAtMs = uid !== null ? maybeLastUsedAtMs : maybeSignCount;
      const existing = credentials.get(credentialId);
      if (!existing || !existing.active) throw new Error("UNKNOWN_OR_REVOKED_CREDENTIAL");
      requireCurrentSecurityEpoch(existing, users.get(existing.uid));
      if (uid !== null && !constantTimeEqualStr(existing.uid, uid)) {
        throw new Error("CREDENTIAL_OWNERSHIP_CONFLICT");
      }
      if (!existing.backupEligible && signCount > 0 && signCount <= Number(existing.signCount || 0)) {
        throw new Error("WEBAUTHN_COUNTER_REGRESSION");
      }
      credentials.set(credentialId, { ...existing, signCount, lastUsedAtMs });
    },
    async renameCredential(credentialId, uid, label, nowMs) {
      const existing = credentials.get(credentialId);
      if (!existing || !constantTimeEqualStr(existing.uid, uid)) return null;
      const updated = { ...existing, label, updatedAtMs: nowMs };
      credentials.set(credentialId, updated);
      return updated;
    },
    async revokeCredential(credentialId, uid, nowMs) {
      const existing = credentials.get(credentialId);
      if (!existing || !constantTimeEqualStr(existing.uid, uid)) return null;
      const updated = {
        ...existing,
        active: false,
        revokedAtMs: existing.revokedAtMs || nowMs
      };
      credentials.set(credentialId, updated);
      if (existing.active) {
        const profile = users.get(uid);
        users.set(uid, { ...(profile || { userId: uid }), securityFactorVersion: currentFactorVersion(profile) + 1 });
      }
      return updated;
    },

    // Server-Side Encrypted TOTP State (atomic verification transactions)
    async getTotpState(uid) {
      const state = totpState.get(uid) || null;
      if (!state) return null;
      try { requireCurrentSecurityEpoch(state, users.get(uid)); return state; }
      catch { return null; }
    },
    async saveTotpState(uid, state, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const profile = users.get(uid);
      const securityEpoch = currentSecurityEpoch(profile);
      const factorVersion = currentFactorVersion(profile);
      if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
      totpState.set(uid, { ...state, pendingSecurityEpoch: securityEpoch, pendingFactorVersion: factorVersion });
    },
    async deleteTotpState(uid) {
      totpState.delete(uid);
    },
    async confirmTotpTransaction(uid, confirmFn, nowMs, grantParams = null) {
      const state = totpState.get(uid) || null;
      const securityEpoch = currentSecurityEpoch(users.get(uid));
      const factorVersion = currentFactorVersion(users.get(uid));
      if (Number(state?.pendingSecurityEpoch ?? 0) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      if (Number(state?.pendingFactorVersion ?? 0) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
      const res = await confirmFn(state);
      if (!res.ok) return res;
      if (currentSecurityEpoch(users.get(uid)) !== securityEpoch || currentFactorVersion(users.get(uid)) !== factorVersion || totpState.get(uid) !== state) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      if (grantParams) {
        consumeStrongAuthGrantInMemory(grantParams);
      }
      const next = {
        uid,
        enabled: true,
        securityEpoch,
        activeEncrypted: state.pendingEncrypted,
        lastUsedStep: res.matchedStep,
        pendingEncrypted: null,
        pendingExpiresAtMs: null,
        configuredAtMs: nowMs,
        updatedAtMs: nowMs
      };
      totpState.set(uid, next);
      users.set(uid, { ...(users.get(uid) || { userId: uid }), securityFactorVersion: factorVersion + 1 });
      return { ok: true, state: next, matchedStep: res.matchedStep };
    },
    async verifyTotpTransaction(uid, verifyFn, nowMs, grantSpec) {
      const securityEpoch = currentSecurityEpoch(users.get(uid));
      const grant = makeIssuedGrantRecord(uid, grantSpec?.grantId, grantSpec?.binding, nowMs, "SERVER_TOTP", securityEpoch);
      const state = totpState.get(uid) || null;
      if (state) requireCurrentSecurityEpoch(state, users.get(uid));
      const res = await verifyFn(state);
      if (!res.ok) return res;
      if (totpState.get(uid) !== state || currentSecurityEpoch(users.get(uid)) !== securityEpoch) return { ok: false, reason: "TOTP_CONCURRENT_RETRY", httpStatus: 409 };
      if (strongAuthGrants.has(grant.grantId)) throw new Error("STRONG_AUTH_GRANT_EXISTS");
      const next = {
        ...state,
        lastUsedStep: res.matchedStep,
        updatedAtMs: nowMs
      };
      totpState.set(uid, next);
      strongAuthGrants.set(grant.grantId, grant);
      return { ok: true, state: next, matchedStep: res.matchedStep, grant };
    },
    async disableTotpTransaction(uid, verifyFn, grantParams = null) {
      const state = totpState.get(uid) || null;
      if (!state?.enabled || !state?.activeEncrypted) {
        return { ok: true, alreadyDisabled: true };
      }
      const res = await verifyFn(state);
      if (!res.ok) return res;
      if (totpState.get(uid) !== state) return { ok: false, reason: "TOTP_CONCURRENT_RETRY", httpStatus: 409 };
      if (grantParams) consumeStrongAuthGrantInMemory(grantParams);
      totpState.delete(uid);
      const profile = users.get(uid);
      users.set(uid, { ...(profile || { userId: uid }), securityFactorVersion: currentFactorVersion(profile) + 1 });
      return { ok: true };
    },

    // Salted Recovery Codes
    async getRecoveryState(uid) {
      return recoveryState.get(uid) || null;
    },
    async saveRecoveryState(uid, state, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const profile = users.get(uid);
      const securityEpoch = currentSecurityEpoch(profile);
      if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== currentFactorVersion(profile)) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
      recoveryState.set(uid, { ...state, securityEpoch });
    },
    async consumeMatchingRecoveryCode(uid, candidateVerifierFn, nowMs, grantSpec) {
      const securityEpoch = currentSecurityEpoch(users.get(uid));
      const grant = makeIssuedGrantRecord(uid, grantSpec?.grantId, grantSpec?.binding, nowMs, "RECOVERY_CODE", securityEpoch);
      const current = recoveryState.get(uid);
      if (!current || !Array.isArray(current.codes)) return { ok: false, reason: "NOT_CONFIGURED" };
      requireCurrentSecurityEpoch(current, users.get(uid));
      for (let i = 0; i < current.codes.length; i++) {
        const entry = current.codes[i];
        if (entry.usedAtMs) continue;
        const matched = await candidateVerifierFn(entry);
        if (matched) {
          // Verification is async: another operation may have replaced this
          // state in the meantime, so never overwrite a stale snapshot.
          if (recoveryState.get(uid) !== current || currentSecurityEpoch(users.get(uid)) !== securityEpoch) return { ok: false, reason: "INVALID_OR_USED_CODE" };
          if (strongAuthGrants.has(grant.grantId)) throw new Error("STRONG_AUTH_GRANT_EXISTS");
          const updatedCodes = current.codes.map((c, idx) =>
            idx === i ? { ...c, usedAtMs: nowMs } : c
          );
          recoveryState.set(uid, { ...current, codes: updatedCodes });
          strongAuthGrants.set(grant.grantId, grant);
          const remainingCount = updatedCodes.filter((c) => !c.usedAtMs).length;
          return { ok: true, remainingCount, grant };
        }
      }
      return { ok: false, reason: "INVALID_OR_USED_CODE" };
    },

    async executeRecoveryFactorResetTransaction(
      uid,
      { verifyPrimaryFn, verifySecondaryFn, nowMs, holdDurationMs = 24 * 60 * 60 * 1000 }
    ) {
      const current = recoveryState.get(uid);
      if (!current || !Array.isArray(current.codes)) {
        return { ok: false, reason: "RECOVERY_NOT_CONFIGURED", httpStatus: 400 };
      }
      const securityEpoch = currentSecurityEpoch(users.get(uid));
      requireCurrentSecurityEpoch(current, users.get(uid));
      const unusedIndices = [];
      for (let i = 0; i < current.codes.length; i++) {
        if (!current.codes[i].usedAtMs) unusedIndices.push(i);
      }
      if (unusedIndices.length < 2) {
        return { ok: false, reason: "INSUFFICIENT_RECOVERY_CODES_FOR_RESET", httpStatus: 403 };
      }

      let primaryIdx = -1;
      for (const idx of unusedIndices) {
        if (await verifyPrimaryFn(current.codes[idx])) {
          primaryIdx = idx;
          break;
        }
      }
      if (primaryIdx < 0) {
        return { ok: false, reason: "INVALID_OR_USED_RECOVERY_CODE", httpStatus: 403 };
      }

      let secondaryIdx = -1;
      for (const idx of unusedIndices) {
        if (idx === primaryIdx) continue;
        if (await verifySecondaryFn(current.codes[idx])) {
          secondaryIdx = idx;
          break;
        }
      }
      if (secondaryIdx < 0) {
        return { ok: false, reason: "DISTINCT_SECOND_RECOVERY_CODE_REQUIRED", httpStatus: 403 };
      }

      if (recoveryState.get(uid) !== current || currentSecurityEpoch(users.get(uid)) !== securityEpoch) {
        throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
      }

      const updatedCodes = current.codes.map((c, idx) =>
        idx === primaryIdx || idx === secondaryIdx ? { ...c, usedAtMs: nowMs } : c
      );
      recoveryState.set(uid, { ...current, codes: updatedCodes, securityEpoch: securityEpoch + 1 });

      let revokedCredentialCount = 0;
      for (const [credId, cred] of credentials.entries()) {
        if (cred.uid === uid && cred.active) {
          credentials.set(credId, {
            ...cred,
            active: false,
            revokedAtMs: cred.revokedAtMs || nowMs,
            revokedReason: "RECOVERY_FACTOR_RESET"
          });
          revokedCredentialCount++;
        }
      }

      const hadTotp = Boolean(totpState.get(uid)?.enabled);
      totpState.delete(uid);

      const recoveryHoldUntilMs = nowMs + holdDurationMs;
      const prevUser = users.get(uid) || { userId: uid };
      users.set(uid, {
        ...prevUser,
        securityEpoch: securityEpoch + 1,
        securityFactorVersion: currentFactorVersion(prevUser) + 1,
        recoveryHoldUntilMs,
        lastRecoveryResetAtMs: nowMs
      });

      const remainingRecoveryCount = updatedCodes.filter((c) => !c.usedAtMs).length;
      const auditId = `rec_reset_${nowMs}`;
      trustedSecurityAudit.set(`${uid}/${auditId}`, {
        uid,
        eventType: "RECOVERY_FACTOR_RESET_EXECUTED",
        category: "DEVICE_CREDENTIAL_AUTHENTICATION",
        titleAr: "إعادة تعيين عوامل الأمان عبر الاسترداد (تجميد توقيع 24 ساعة)",
        detailAr: `تم إلغاء ${revokedCredentialCount} مفتاح مرور وتعطيل TOTP وتفعيل مهلة أمان 24 ساعة قبل أي توقيع جديد.`,
        severity: "CRITICAL",
        trustSource: "SERVER_TRUSTED",
        createdAtMs: nowMs
      });
      return {
        ok: true,
        revokedCredentialCount,
        totpDisabled: hadTotp,
        remainingRecoveryCount,
        recoveryHoldUntilMs
      };
    },

    // Rate Limiter
    async checkAndIncrementRateLimit(bucketKey, limit, windowMs, nowMs) {
      const existing = rateLimits.get(bucketKey);
      if (!existing || nowMs >= existing.resetAtMs) {
        const next = { count: 1, resetAtMs: nowMs + windowMs };
        rateLimits.set(bucketKey, next);
        return { allowed: true, remaining: Math.max(0, limit - 1), resetAtMs: next.resetAtMs };
      }
      if (existing.count >= limit) {
        return { allowed: false, remaining: 0, resetAtMs: existing.resetAtMs };
      }
      const next = { count: existing.count + 1, resetAtMs: existing.resetAtMs };
      rateLimits.set(bucketKey, next);
      return { allowed: true, remaining: Math.max(0, limit - next.count), resetAtMs: next.resetAtMs };
    },
    async resetRateLimit(bucketKey) {
      rateLimits.delete(bucketKey);
    },

    // Users & Authoritative Identity Status
    async getUserProfile(uid) {
      return users.get(uid) || null;
    },
    async findUsersByDocumentDigest(digestHash) {
      const clean = String(digestHash || "").trim().toLowerCase();
      if (!clean) return [];
      const matches = [];
      for (const [docUid, profile] of users.entries()) {
        if (String(profile.identityDocumentDigest || "").trim().toLowerCase() === clean) {
          matches.push({ uid: profile.userId || docUid, ...profile });
        }
      }
      return matches;
    },
    async saveUserIdentityVerification(uid, fields) {
      const prev = users.get(uid) || { userId: uid };
      const cleaned = { ...prev, ...fields };
      if (cleaned.verifiedAt && typeof cleaned.verifiedAt === "object" && cleaned.verifiedAt.__firestoreTimestampMs) {
        cleaned.verifiedAt = cleaned.verifiedAt.__firestoreTimestampMs;
      }
      if (cleaned.updatedAt && typeof cleaned.updatedAt === "object" && cleaned.updatedAt.__firestoreTimestampMs) {
        cleaned.updatedAt = cleaned.updatedAt.__firestoreTimestampMs;
      }
      users.set(uid, cleaned);
      return cleaned;
    },

    // Contracts lookup & authoritative approval / signing / completion transactions
    async getContract(contractId) {
      return contracts.get(contractId) || null;
    },
    async joinContractByInvite({ inviteCode, uid, nowMs, principal }) {
      const invite = invites.get(inviteCode);
      const contract = invite ? contracts.get(invite.contractId) : null;
      const result = validateInviteForJoin(invite, contract, inviteCode, uid, principal);
      if (result.alreadyMember) return result;
      // No await occurs between validation and these writes, so racing callers
      // cannot both validate the same in-memory invite.
      contracts.set(result.contractId, {
        ...contract, memberUids: [...contract.memberUids, uid],
        status: "PENDING_APPROVALS", updatedAt: nowMs
      });
      invites.set(inviteCode, { ...invite, status: "CLOSED" });
      return result;
    },
    getInviteForTest(inviteCode) {
      return invites.get(inviteCode) || null;
    },
    async getSignatureDoc(contractId, sigDocId) {
      return signatures.get(`${contractId}/${sigDocId}`) || null;
    },
    seedContract(contractId, data) {
      contracts.set(contractId, data);
    },
    async countActiveContractApprovals(contractId, contract, authoritativeHash) {
      if (!contract || !Array.isArray(contract.memberUids)) return 0;
      const version = Math.max(1, Number(contract.version || 1));
      let count = 0;
      for (const mUid of contract.memberUids) {
        const app = approvals.get(`${contractId}/${mUid}_v${version}`);
        if (app && app.status === "ACTIVE" && constantTimeEqualStr(app.snapshotHash, authoritativeHash)) {
          count++;
        }
      }
      return count;
    },
    async approveContractTransaction({
      contractId,
      uid,
      approverName,
      authMethod,
      strongAuthGrantId = null,
      requireStrongAuthGrant = true,
      expectedSnapshotHash,
      expectedVersion,
      sessionId = null,
      nowMs
    }) {
      const contract = contracts.get(contractId);
      if (!contract) throw new Error("CONTRACT_NOT_FOUND");
      if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
        throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
      }
      if (!["DRAFT", "PENDING_APPROVALS", "SIGNED"].includes(String(contract.status || ""))) {
        throw new Error("CONTRACT_NOT_APPROVABLE_IN_STATUS");
      }

      const version = Math.max(1, Number(contract.version || 1));
      if (expectedVersion !== undefined && expectedVersion !== null && Number(expectedVersion) !== version) {
        throw new Error("CONTRACT_VERSION_MISMATCH");
      }

      const authoritativeHash =
        typeof contract.terms === "string" && contract.terms.length > 0
          ? await computeCanonicalSnapshotHashV3(contract)
          : String(contract.snapshotHash || "");

      if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
      if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
        throw new Error("CONTRACT_INTEGRITY_MISMATCH");
      }
      if (expectedSnapshotHash && !constantTimeEqualStr(expectedSnapshotHash, authoritativeHash)) {
        throw new Error("EXPECTED_SNAPSHOT_HASH_MISMATCH");
      }

      const profile = users.get(uid);
      assertNoActiveRecoveryHold(profile, nowMs);

      let resolvedAuthMethod = authMethod;
      if (requireStrongAuthGrant || strongAuthGrantId) {
        const consumedGrant = consumeStrongAuthGrantInMemory({
          grantId: strongAuthGrantId,
          uid,
          action: "CONTRACT_APPROVE",
          targetId: contractId,
          contractVersion: version,
          snapshotHash: authoritativeHash,
          sessionId,
          allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
          nowMs
        });
        resolvedAuthMethod = consumedGrant.authMethod;
      }

      const approvalId = `${uid}_v${version}`;
      const record = {
        approvalId,
        contractId,
        uid,
        approverName,
        snapshotHash: authoritativeHash,
        version,
        attachmentHashes: Array.isArray(contract.attachmentHashes)
          ? [...contract.attachmentHashes].sort()
          : [],
        authMethod: resolvedAuthMethod,
        status: "ACTIVE",
        approvedAtMs: nowMs
      };
      approvals.set(`${contractId}/${approvalId}`, record);

      // Supersede older versions for this uid cleanly
      for (const [k, existing] of approvals.entries()) {
        if (
          k.startsWith(`${contractId}/`) &&
          k !== `${contractId}/${approvalId}` &&
          existing.uid === uid &&
          existing.status === "ACTIVE"
        ) {
          approvals.set(k, { ...existing, status: "SUPERSEDED", supersededAtMs: nowMs });
        }
      }

      let activeApprovalCount = 0;
      for (const mUid of contract.memberUids) {
        const app = approvals.get(`${contractId}/${mUid}_v${version}`);
        if (app && app.status === "ACTIVE" && app.snapshotHash === authoritativeHash) {
          activeApprovalCount++;
        }
      }

      return {
        approval: record,
        authoritativeHash,
        version,
        activeApprovalCount,
        contract
      };
    },

    async signContractTransaction({
      contractId,
      uid,
      signerName,
      signerEmail,
      verifiedPhone,
      phoneVerified,
      signatureSvgPath,
      signatureImageBase64,
      signatureHash,
      deviceModel,
      strongAuthGrantId = null,
      requireStrongAuthGrant = true,
      expectedSnapshotHash,
      sessionId = null,
      nowMs
    }) {
      const contract = contracts.get(contractId);
      if (!contract) throw new Error("CONTRACT_NOT_FOUND");
      if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
        throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
      }
      if (!["DRAFT", "PENDING_APPROVALS", "SIGNED"].includes(String(contract.status || ""))) {
        throw new Error("CONTRACT_NOT_SIGNABLE_IN_STATUS");
      }

      const version = Math.max(1, Number(contract.version || 1));
      const authoritativeHash =
        typeof contract.terms === "string" && contract.terms.length > 0
          ? await computeCanonicalSnapshotHashV3(contract)
          : String(contract.snapshotHash || "");
      if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
      if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
        throw new Error("CONTRACT_INTEGRITY_MISMATCH");
      }
      if (expectedSnapshotHash && !constantTimeEqualStr(expectedSnapshotHash, authoritativeHash)) {
        throw new Error("EXPECTED_SNAPSHOT_HASH_MISMATCH");
      }

      const callerApproval = approvals.get(`${contractId}/${uid}_v${version}`);
      if (
        !callerApproval ||
        callerApproval.status !== "ACTIVE" ||
        !constantTimeEqualStr(callerApproval.snapshotHash, authoritativeHash)
      ) {
        throw new Error("APPROVAL_REQUIRED_FOR_CURRENT_VERSION");
      }

      const sigDocId = sigDocIdForVersion(uid, version);
      const existingSig = signatures.get(`${contractId}/${sigDocId}`);
      if (isSignatureValidForVersionAndHash(existingSig, version, authoritativeHash)) {
        throw new Error("ALREADY_SIGNED_BY_USER");
      }

      const profile = users.get(uid);
      assertNoActiveRecoveryHold(profile, nowMs);

      if (requireStrongAuthGrant || strongAuthGrantId) {
        consumeStrongAuthGrantInMemory({
          grantId: strongAuthGrantId,
          uid,
          action: "CONTRACT_SIGN",
          targetId: contractId,
          contractVersion: version,
          snapshotHash: authoritativeHash,
          sessionId,
          allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
          nowMs
        });
      }

      const authoritativeVerStatus =
        profile?.verificationStatus === "manually_reviewed"
          ? "manually_reviewed"
          : "google_verified";
      const authoritativeProofHash =
        authoritativeVerStatus !== "google_verified" ? profile?.verificationIdHash || null : null;

      // Authoritative signature hash computed strictly on the server
      const serverSignatureHash = await sha256Hex(`${signatureSvgPath}|${authoritativeHash}|v${version}|${uid}`);

      const role = uid === contract.creatorId ? "CREATOR" : "COUNTERPARTY";
      const sigDoc = {
        userId: uid,
        memberUids: contract.memberUids,
        signerName,
        signerEmail,
        ...(verifiedPhone ? { verifiedPhone } : {}),
        phoneVerified: Boolean(phoneVerified && verifiedPhone),
        role,
        signatureSvgPath,
        ...(signatureImageBase64 ? { signatureImageBase64 } : {}),
        signatureHash: serverSignatureHash,
        deviceModel,
        verificationStatus: authoritativeVerStatus,
        ...(authoritativeProofHash ? { verificationProofHash: authoritativeProofHash } : {}),
        contractHashAtSigning: authoritativeHash,
        contractVersion: version,
        acceptedTerms: true,
        signedAt: nowMs
      };
      signatures.set(`${contractId}/${sigDocId}`, sigDoc);

      let validSigCount = 0;
      let validApprovalCount = 0;
      for (const mUid of contract.memberUids) {
        const s = signatures.get(`${contractId}/${sigDocIdForVersion(mUid, version)}`);
        if (isSignatureValidForVersionAndHash(s, version, authoritativeHash)) {
          validSigCount++;
        }
        const a = approvals.get(`${contractId}/${mUid}_v${version}`);
        if (a && a.status === "ACTIVE" && constantTimeEqualStr(a.snapshotHash, authoritativeHash)) {
          validApprovalCount++;
        }
      }

      const allSignedAndApproved =
        contract.memberUids.length >= 2 &&
        validSigCount >= contract.memberUids.length &&
        validApprovalCount >= contract.memberUids.length;

      const nextStatus = allSignedAndApproved ? "SIGNED" : "PENDING_APPROVALS";
      const refCode =
        contract.authenticityRefCode ||
        (await generateAuthenticityRefCode(contractId, authoritativeHash));

      const updatedContract = {
        ...contract,
        signatureCount: validSigCount,
        status: nextStatus,
        authenticityRefCode: refCode,
        updatedAt: nowMs
      };
      contracts.set(contractId, updatedContract);

      const logId = `srv_sign_${uid}_${nowMs}`;
      auditLogs.set(`${contractId}/${logId}`, {
        actorUid: uid,
        actorName: signerName,
        memberUids: contract.memberUids,
        action: nextStatus === "SIGNED" ? "LOCKED" : "SIGNED",
        summary:
          nextStatus === "SIGNED"
            ? `تم توقيع ${signerName} وقفل العقد بالبصمة الرقمية (تحقق الخادم)`
            : `تم توقيع ${signerName} (بانتظار موافقة وتوقيع الطرف الآخر)`,
        snapshotHash: authoritativeHash,
        deviceInfo: deviceModel,
        trustSource: "SERVER_TRUSTED",
        createdAt: nowMs
      });

      return {
        contract: updatedContract,
        signature: sigDoc,
        refCode,
        authoritativeHash,
        version,
        validSigCount,
        validApprovalCount,
        nextStatus
      };
    },

    async completeContractTransaction({ contractId, uid, actorName = "عضو", deviceModel = "Android Device", nowMs }) {
      const contract = contracts.get(contractId);
      if (!contract) throw new Error("CONTRACT_NOT_FOUND");
      if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
        throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
      }
      if (String(contract.status || "") !== "SIGNED") {
        throw new Error("CONTRACT_NOT_SIGNED");
      }
      const version = Math.max(1, Number(contract.version || 1));
      const authoritativeHash =
        typeof contract.terms === "string" && contract.terms.length > 0
          ? await computeCanonicalSnapshotHashV3(contract)
          : String(contract.snapshotHash || "");
      if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
      if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
        throw new Error("CONTRACT_INTEGRITY_MISMATCH");
      }
      if (contract.memberUids.length < 2) {
        throw new Error("INSUFFICIENT_PARTIES_FOR_COMPLETION");
      }

      let validSigCount = 0;
      let validApprovalCount = 0;
      for (const mUid of contract.memberUids) {
        const s = signatures.get(`${contractId}/${sigDocIdForVersion(mUid, version)}`);
        if (isSignatureValidForVersionAndHash(s, version, authoritativeHash)) {
          validSigCount++;
        }
        const a = approvals.get(`${contractId}/${mUid}_v${version}`);
        if (a && a.status === "ACTIVE" && constantTimeEqualStr(a.snapshotHash, authoritativeHash)) {
          validApprovalCount++;
        }
      }
      if (validSigCount < contract.memberUids.length || validApprovalCount < contract.memberUids.length) {
        throw new Error("SIGNATURES_OR_APPROVALS_INCOMPLETE");
      }

      const refCode =
        contract.authenticityRefCode ||
        (await generateAuthenticityRefCode(contractId, authoritativeHash));

      const updatedContract = {
        ...contract,
        status: "COMPLETED",
        signatureCount: validSigCount,
        authenticityRefCode: refCode,
        updatedAt: nowMs
      };
      contracts.set(contractId, updatedContract);

      const logId = `srv_complete_${uid}_${nowMs}`;
      auditLogs.set(`${contractId}/${logId}`, {
        actorUid: uid,
        actorName,
        memberUids: contract.memberUids,
        action: "COMPLETED",
        summary: "تم إتمام تنفيذ العقد وإغلاقه نهائيًا (تحقق الخادم)",
        snapshotHash: authoritativeHash,
        deviceInfo: deviceModel,
        trustSource: "SERVER_TRUSTED",
        createdAt: nowMs
      });

      return {
        contract: updatedContract,
        refCode,
        authoritativeHash,
        version,
        validSigCount,
        validApprovalCount
      };
    },

    listTrustedAuditLogsForContract(contractId) {
      const out = [];
      for (const [k, v] of auditLogs.entries()) {
        if (k.startsWith(`${contractId}/`)) out.push(v);
      }
      return out;
    },
    listTrustedSecurityAuditForUser(uid) {
      const out = [];
      for (const [k, v] of trustedSecurityAudit.entries()) {
        if (k.startsWith(`${uid}/`)) out.push(v);
      }
      return out;
    },

    async syncSignatureMembersTransaction({ contractId, uid }) {
      const contract = contracts.get(contractId);
      if (!contract) throw new Error("CONTRACT_NOT_FOUND");
      if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
        throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
      }
      const maxVer = Math.max(1, Number(contract.version || 1));
      let updatedCount = 0;
      for (const mUid of contract.memberUids) {
        for (let v = 1; v <= maxVer; v++) {
          const key = `${contractId}/${sigDocIdForVersion(mUid, v)}`;
          const sig = signatures.get(key);
          if (sig) {
            const prevMembers = Array.isArray(sig.memberUids) ? sig.memberUids : [];
            if (!contract.memberUids.every((m) => prevMembers.includes(m))) {
              signatures.set(key, { ...sig, memberUids: [...contract.memberUids] });
              updatedCount++;
            }
          }
        }
      }
      return { updatedCount, memberUids: contract.memberUids };
    },

    // QR Challenges
    async saveQrChallenge(challengeHash, doc) {
      if (qrChallenges.has(challengeHash)) {
        throw new Error("QR_CHALLENGE_ALREADY_EXISTS");
      }
      qrChallenges.set(challengeHash, doc);
    },
    async getQrChallenge(challengeHash) {
      return qrChallenges.get(challengeHash) || null;
    },
    async revokeQrChallenge(challengeHash, uid, nowMs) {
      const existing = qrChallenges.get(challengeHash);
      if (!existing) throw new Error("QR_NOT_FOUND");
      if (!constantTimeEqualStr(existing.issuerUid, uid)) throw new Error("FORBIDDEN_QR_NOT_ISSUER");
      if (existing.status !== "ACTIVE") throw new Error("QR_NOT_ACTIVE");
      const updated = { ...existing, status: "REVOKED", revokedAtMs: nowMs };
      qrChallenges.set(challengeHash, updated);
      return updated;
    },
    async consumeQrChallenge(challengeHash, consumerUid, nowMs, validators = {}) {
      const existing = qrChallenges.get(challengeHash);
      if (!existing) throw new Error("QR_NOT_FOUND");
      if (existing.status !== "ACTIVE") throw new Error("QR_NOT_ACTIVE");
      if (nowMs >= existing.expiresAtMs) throw new Error("QR_EXPIRED");
      if (validators.requireSelfOwner && existing.issuerUid !== consumerUid) {
        throw new Error("QR_SESSION_OWNER_MISMATCH");
      }
      if (validators.forbidSelfScan && existing.issuerUid === consumerUid) {
        throw new Error("QR_SELF_SCAN_FORBIDDEN");
      }
      if (validators.requireStrongAuthGrant) {
        const profile = users.get(consumerUid);
        assertNoActiveRecoveryHold(profile, nowMs);
        consumeStrongAuthGrantInMemory({
          grantId: validators.strongAuthGrantId,
          uid: consumerUid,
          action: "QR_CONSUME",
          targetId: challengeHash,
          contractVersion: existing.agreementVersion ?? null,
          snapshotHash: existing.agreementSnapshotHash || null,
          sessionId: validators.sessionId || null,
          challengeHash,
          allowedMethods: validators.allowedMethods || null,
          nowMs
        });
      }
      const updated = {
        ...existing,
        status: "CONSUMED",
        consumedAtMs: nowMs,
        consumedByUid: consumerUid
      };
      qrChallenges.set(challengeHash, updated);
      return updated;
    },

    // Agreement Authenticity
    async getAuthenticityProof(refCode) {
      return authenticity.get(refCode) || null;
    },
    async saveAuthenticityProof(refCode, doc) {
      const prev = authenticity.get(refCode);
      if (prev && (!prev.contractId || prev.contractId !== doc.contractId)) {
        throw new Error("AUTHENTICITY_REFERENCE_CONFLICT");
      }
      if (prev?.revoked && !doc.revoked) {
        throw new Error("AUTHENTICITY_CANNOT_UNREVOKE");
      }
      const history = mergePdfHistory(
        prev?.exportedPdfSha256History,
        doc.exportedPdfSha256History,
        doc.exportedPdfSha256
      );
      const latestPdf = doc.exportedPdfSha256 || history[history.length - 1] || prev?.exportedPdfSha256 || null;
      const merged = {
        ...(prev || {}),
        ...doc,
        exportedPdfSha256: latestPdf,
        exportedPdfSha256History: history
      };
      authenticity.set(refCode, merged);
      return merged;
    }
  };
}

// =========================================================================
// 2. Persistent Firestore REST API Store (Service Account OAuth2 JWT + RunTransaction)
// =========================================================================

function pemToArrayBuffer(pem) {
  const clean = String(pem || "")
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const bin = atob(clean);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes.buffer;
}

function toFirestoreValue(val) {
  if (val === null || val === undefined) return { nullValue: null };
  if (typeof val === "object" && "__firestoreTimestampMs" in val) {
    return { timestampValue: new Date(Number(val.__firestoreTimestampMs)).toISOString() };
  }
  if (typeof val === "boolean") return { booleanValue: val };
  if (typeof val === "number") {
    if (Number.isInteger(val)) return { integerValue: String(val) };
    return { doubleValue: val };
  }
  if (typeof val === "string") return { stringValue: val };
  if (Array.isArray(val)) {
    return { arrayValue: { values: val.map((v) => toFirestoreValue(v)) } };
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

function fromFirestoreValue(v) {
  if (!v || typeof v !== "object") return null;
  if ("nullValue" in v) return null;
  if ("booleanValue" in v) return Boolean(v.booleanValue);
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return Number(v.doubleValue);
  if ("stringValue" in v) return String(v.stringValue);
  if ("timestampValue" in v) return String(v.timestampValue);
  if ("arrayValue" in v) {
    return (v.arrayValue?.values || []).map((item) => fromFirestoreValue(item));
  }
  if ("mapValue" in v) {
    const out = {};
    for (const [k, inner] of Object.entries(v.mapValue?.fields || {})) {
      out[k] = fromFirestoreValue(inner);
    }
    return out;
  }
  return null;
}

function fromFirestoreDoc(docJson) {
  if (!docJson || !docJson.fields) return null;
  const out = {};
  if (docJson.name) {
    out.__docId = String(docJson.name).split("/").pop();
  }
  for (const [k, v] of Object.entries(docJson.fields)) {
    out[k] = fromFirestoreValue(v);
  }
  return out;
}

function toFirestoreFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj || {})) {
    if (v !== undefined) fields[k] = toFirestoreValue(v);
  }
  return fields;
}

function isAbortOrTimeoutErr(err) {
  const name = String(err?.name || "");
  const msg = String(err?.message || err || "");
  return name === "AbortError" || /REQUEST_TIMEOUT|TIMEOUT_AFTER_|aborted/i.test(msg);
}

export function createFirestoreRestStore({
  projectId,
  databaseId,
  clientEmail,
  privateKeyPem,
  apiOrigin = "https://firestore.googleapis.com",
  useEmulatorNoAuth = false,
  fetchImpl = fetch,
  requestTimeoutMs = 4500,
  nowMsProvider = () => Date.now()
}) {
  const dbPath = `projects/${projectId}/databases/${databaseId}/documents`;
  const cleanOrigin = String(apiOrigin || "https://firestore.googleapis.com").replace(/\/+$/, "");
  const baseUrl = `${cleanOrigin}/v1/${dbPath}`;

  let cachedToken = null;
  let tokenExpiresAtMs = 0;

  async function fetchWithTimeout(url, options = {}, timeoutMs = requestTimeoutMs) {
    if (!timeoutMs || timeoutMs <= 0 || typeof AbortController === "undefined") {
      return fetchImpl(url, options);
    }
    const controller = new AbortController();
    const timer = setTimeout(() => {
      controller.abort(new Error(`REQUEST_TIMEOUT_${timeoutMs}MS`));
    }, timeoutMs);
    try {
      return await fetchImpl(url, { ...options, signal: controller.signal });
    } finally {
      clearTimeout(timer);
    }
  }

  async function getAccessToken() {
    if (useEmulatorNoAuth) {
      return "owner";
    }
    const now = nowMsProvider();
    if (cachedToken && now < tokenExpiresAtMs - 60_000) {
      return cachedToken;
    }
    const iat = Math.floor(now / 1000);
    const exp = iat + 3600;
    const header = toBase64Url(new TextEncoder().encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
    const payload = toBase64Url(
      new TextEncoder().encode(
        JSON.stringify({
          iss: clientEmail,
          scope: "https://www.googleapis.com/auth/datastore",
          aud: "https://oauth2.googleapis.com/token",
          iat,
          exp
        })
      )
    );
    const signingInput = new TextEncoder().encode(`${header}.${payload}`);
    const cryptoKey = await crypto.subtle.importKey(
      "pkcs8",
      pemToArrayBuffer(privateKeyPem),
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["sign"]
    );
    const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", cryptoKey, signingInput));
    const assertion = `${header}.${payload}.${toBase64Url(sig)}`;

    let res;
    try {
      res = await fetchWithTimeout("https://oauth2.googleapis.com/token", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${encodeURIComponent(assertion)}`
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`OAUTH_TOKEN_TIMEOUT:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok) {
      throw new Error(`OAUTH_TOKEN_ERROR:${res.status}`);
    }
    const data = await res.json();
    cachedToken = data.access_token;
    tokenExpiresAtMs = now + Number(data.expires_in || 3600) * 1000;
    return cachedToken;
  }

  function extractRelDocPath(docName) {
    const full = String(docName || "");
    if (full.startsWith(`${dbPath}/`)) {
      return full.slice(dbPath.length + 1);
    }
    const marker = "/documents/";
    const idx = full.indexOf(marker);
    return idx >= 0 ? full.slice(idx + marker.length) : full;
  }

  async function getDocsBatch(relPaths, transactionId = null, versions = null) {
    const uniquePaths = Array.from(new Set((relPaths || []).filter(Boolean)));
    const resultMap = new Map();
    if (uniquePaths.length === 0) return resultMap;
    const token = await getAccessToken();
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}:batchGet`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          documents: uniquePaths.map((p) => `${dbPath}/${p}`),
          ...(transactionId ? { transaction: transactionId } : {})
        })
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:batchGet:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok) throw new Error(`FIRESTORE_BATCH_GET_FAILED:${res.status}`);
    const rows = await res.json();
    if (Array.isArray(rows)) {
      for (const row of rows) {
        if (row?.found?.name) {
          versions?.set(extractRelDocPath(row.found.name), row.found.updateTime);
          resultMap.set(extractRelDocPath(row.found.name), fromFirestoreDoc(row.found));
        } else if (row?.missing) {
          resultMap.set(extractRelDocPath(row.missing), null);
        }
      }
    }
    return resultMap;
  }

  async function getDoc(relPath, transactionId = null) {
    if (transactionId) {
      const map = await getDocsBatch([relPath], transactionId);
      return map.get(relPath) ?? null;
    }
    const token = await getAccessToken();
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}/${relPath}`, {
        headers: { Authorization: `Bearer ${token}` }
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:getDoc:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`FIRESTORE_GET_FAILED:${res.status}`);
    return fromFirestoreDoc(await res.json());
  }

  async function putDoc(relPath, data) {
    const token = await getAccessToken();
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}/${relPath}`, {
        method: "PATCH",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({ fields: toFirestoreFields(data) })
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:putDoc:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok) throw new Error(`FIRESTORE_PATCH_FAILED:${res.status}`);
    return data;
  }

  async function mergeDoc(relPath, data) {
    const token = await getAccessToken();
    const keys = Object.keys(data).filter((k) => data[k] !== undefined);
    const maskParams = keys.map((k) => `updateMask.fieldPaths=${encodeURIComponent(k)}`).join("&");
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}/${relPath}?${maskParams}`, {
        method: "PATCH",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({ fields: toFirestoreFields(data) })
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:mergeDoc:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok) throw new Error(`FIRESTORE_MERGE_FAILED:${res.status}`);
    return data;
  }

  async function deleteDoc(relPath) {
    const token = await getAccessToken();
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}/${relPath}`, {
        method: "DELETE",
        headers: { Authorization: `Bearer ${token}` }
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:deleteDoc:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok && res.status !== 404) {
      throw new Error(`FIRESTORE_DELETE_FAILED:${res.status}`);
    }
  }

  async function runQuery(structuredQuery) {
    const token = await getAccessToken();
    let res;
    try {
      res = await fetchWithTimeout(`${baseUrl}:runQuery`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({ structuredQuery })
      });
    } catch (err) {
      if (isAbortOrTimeoutErr(err)) {
        throw new Error(`FIRESTORE_REQUEST_TIMEOUT:runQuery:${requestTimeoutMs}`);
      }
      throw err;
    }
    if (!res.ok) throw new Error(`FIRESTORE_QUERY_FAILED:${res.status}`);
    const rows = await res.json();
    return rows.map((r) => (r.document ? fromFirestoreDoc(r.document) : null)).filter(Boolean);
  }

  async function runInTransaction(fn, { maxRetries = 8, maxWallMs = 18000, retrySpreadMs = 40 } = {}) {
    const txStartedAtMs = Date.now();
    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      if (attempt > 0 && maxWallMs > 0 && Date.now() - txStartedAtMs >= maxWallMs) {
        throw new Error("FIRESTORE_TX_COMMIT_FAILED:409");
      }
      const token = await getAccessToken();
      let beginRes;
      try {
        beginRes = await fetchWithTimeout(`${baseUrl}:beginTransaction`, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({ options: { readWrite: {} } })
        });
      } catch (err) {
        if (isAbortOrTimeoutErr(err)) {
          throw new Error(`FIRESTORE_REQUEST_TIMEOUT:beginTransaction:${requestTimeoutMs}`);
        }
        throw err;
      }
      if (!beginRes.ok) throw new Error(`FIRESTORE_TX_BEGIN_FAILED:${beginRes.status}`);
      const { transaction } = await beginRes.json();

      let commitPhase = false;
      try {
        const { writes, result } = await fn(transaction);
        if (writes && writes.length > 0) {
          commitPhase = true;
          let commitRes;
          try {
            commitRes = await fetchWithTimeout(`${baseUrl}:commit`, {
              method: "POST",
              headers: {
                Authorization: `Bearer ${token}`,
                "Content-Type": "application/json"
              },
              body: JSON.stringify({ transaction, writes })
            });
          } catch (commitErr) {
            // Transport drop or timeout AFTER :commit was sent: Firestore may have already committed!
            // Fail closed WITHOUT rolling back or retrying to guarantee zero duplicate consumption.
            const detail = String(commitErr?.message || commitErr || "COMMIT_TRANSPORT_FAILURE");
            const uncertain = new Error(`FIRESTORE_TX_COMMIT_UNCERTAIN:${detail}`);
            uncertain.uncertainCommit = true;
            uncertain.cause = commitErr;
            throw uncertain;
          }
          if (!commitRes.ok) {
            if (commitRes.status === 504) {
              const uncertain = new Error("FIRESTORE_TX_COMMIT_UNCERTAIN:HTTP_504");
              uncertain.uncertainCommit = true;
              throw uncertain;
            }
            if (commitRes.status === 409 && attempt < maxRetries) {
              // On HTTP 409 ABORTED, Firestore has already terminated the transaction server-side.
              const jitter = Math.floor(Math.random() * (retrySpreadMs * (attempt + 1)));
              await new Promise((r) => setTimeout(r, 15 * (attempt + 1) + jitter));
              continue;
            }
            throw new Error(`FIRESTORE_TX_COMMIT_FAILED:${commitRes.status}`);
          }
        } else {
          await fetchWithTimeout(
            `${baseUrl}:rollback`,
            {
              method: "POST",
              headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
              body: JSON.stringify({ transaction })
            },
            Math.min(2000, requestTimeoutMs)
          ).catch(() => {});
        }
        return result;
      } catch (err) {
        if (err?.uncertainCommit || String(err?.message || "").startsWith("FIRESTORE_TX_COMMIT_UNCERTAIN")) {
          throw err;
        }
        const errMsg = String(err?.message || "");
        const alreadyEndedOn409 = commitPhase && /^FIRESTORE_TX_COMMIT_FAILED:409/.test(errMsg);
        if (!alreadyEndedOn409) {
          await fetchWithTimeout(
            `${baseUrl}:rollback`,
            {
              method: "POST",
              headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
              body: JSON.stringify({ transaction })
            },
            Math.min(2000, requestTimeoutMs)
          ).catch(() => {});
        }
        throw err;
      }
    }
  }

  function encodeSegment(s) {
    // Keep doc IDs strictly identical between HTTP URL paths and REST JSON `name` fields
    return String(s).replace(/[^A-Za-z0-9._-]/g, (ch) => `_u${ch.charCodeAt(0).toString(16)}_`);
  }

  function buildValidatedGrantUpdate(grant, params, profile) {
    validateStrongAuthGrantConsumption(grant, params);
    requireCurrentSecurityEpoch(grant, profile);
    const grantPath = `secureIdStrongAuthGrants/${encodeSegment(params.grantId)}`;
    const cleanGrant = { ...grant };
    delete cleanGrant.__docId;
    const updatedGrant = {
      ...cleanGrant,
      usedAtMs: params.nowMs,
      usedAction: params.action,
      usedTargetId: params.targetId || null,
      usedContractVersion: params.contractVersion ?? null,
      usedSnapshotHash: params.snapshotHash || null,
      usedSessionId: params.sessionId || null,
      usedChallengeHash: params.challengeHash || null
    };
    return {
      grant: updatedGrant,
      grantWrite: {
        update: {
          name: `${dbPath}/${grantPath}`,
          fields: toFirestoreFields(updatedGrant)
        },
        currentDocument: { exists: true }
      }
    };
  }

  async function loadAndValidateGrantInTx(tx, params) {
    if (!params.grantId) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
    const grantPath = `secureIdStrongAuthGrants/${encodeSegment(params.grantId)}`;
    const profilePath = `users/${encodeSegment(params.uid)}`;
    const docs = await getDocsBatch([grantPath, profilePath], tx);
    return buildValidatedGrantUpdate(docs.get(grantPath), params, docs.get(profilePath));
  }

  // Avoid simultaneous lock upgrades on this single-document counter. Each
  // increment must still match the exact version read, including first use.
  async function incrementTotpCounter(path, limit, windowMs, nowMs) {
    for (let attempt = 0; attempt < 3; attempt++) {
      const versions = new Map();
      const docs = await getDocsBatch([path], null, versions);
      const current = docs.get(path);
      if (!docs.has(path) || (versions.has(path) && (!current || !versions.get(path) ||
          !Number.isSafeInteger(current.count) || current.count < 0 ||
          !Number.isSafeInteger(current.resetAtMs)))) {
        throw new Error("FIRESTORE_INVALID_COUNTER");
      }
      const active = current && nowMs < current.resetAtMs;
      if (active && current.count >= limit) {
        return { allowed: false, remaining: 0, resetAtMs: current.resetAtMs };
      }
      const next = active
        ? { count: current.count + 1, resetAtMs: current.resetAtMs }
        : { count: 1, resetAtMs: nowMs + windowMs };
      const token = await getAccessToken();
      const write = {
        update: { name: `${dbPath}/${path}`, fields: toFirestoreFields(next) },
        currentDocument: current ? { updateTime: versions.get(path) } : { exists: false }
      };
      let response;
      try {
        response = await fetchWithTimeout(`${baseUrl}:commit`, {
          method: "POST",
          headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
          body: JSON.stringify({ writes: [write] })
        });
      } catch {
        throw new Error("FIRESTORE_TX_COMMIT_UNCERTAIN:COUNTER");
      }
      if (response.ok) return { allowed: true, remaining: limit - next.count, resetAtMs: next.resetAtMs };
      if (response.status === 504) throw new Error("FIRESTORE_TX_COMMIT_UNCERTAIN:HTTP_504");
      const status = response.status === 400 ? (await response.json().catch(() => null))?.error?.status : null;
      if (response.status !== 409 && status !== "FAILED_PRECONDITION") {
        throw new Error(`FIRESTORE_TX_COMMIT_FAILED:${response.status}`);
      }
      if (attempt < 2) await new Promise(resolve => setTimeout(resolve, 20 + Math.random() * 150));
    }
    throw new Error("FIRESTORE_TX_COMMIT_FAILED:409");
  }

  return {
    isPersistent: true,

    async getSecurityEpoch(uid) {
      return currentSecurityEpoch(await getDoc(`users/${encodeSegment(uid)}`));
    },
    async getSecurityState(uid) {
      const profile = await getDoc(`users/${encodeSegment(uid)}`);
      return { securityEpoch: currentSecurityEpoch(profile), factorVersion: currentFactorVersion(profile) };
    },

    async peekStrongAuthGrant(params) {
      if (!params.grantId) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
      const grantPath = `secureIdStrongAuthGrants/${encodeSegment(params.grantId)}`;
      const grant = await getDoc(grantPath);
      validateStrongAuthGrantConsumption(grant, params);
      requireCurrentSecurityEpoch(grant, await getDoc(`users/${encodeSegment(params.uid)}`));
      return grant;
    },

    async consumeStrongAuthGrant(params) {
      return runInTransaction(async (tx) => {
        const { grant, grantWrite } = await loadAndValidateGrantInTx(tx, params);
        return {
          writes: [grantWrite],
          result: grant
        };
      });
    },

    async createStrongAuthGrant({
      grantId,
      uid,
      authMethod,
      credentialId = null,
      boundAction = null,
      boundTargetId = null,
      boundContractVersion = null,
      boundSnapshotHash = null,
      boundSessionId = null,
      boundChallengeHash = null,
      expectedSecurityEpoch = null,
      nowMs,
      ttlMs = 300_000
    }) {
      const docPath = `secureIdStrongAuthGrants/${encodeSegment(grantId)}`;
      const record = {
        grantId,
        uid,
        authMethod,
        credentialId,
        boundAction: boundAction || null,
        boundTargetId: boundTargetId || null,
        boundContractVersion: boundContractVersion ?? null,
        boundSnapshotHash: boundSnapshotHash ? String(boundSnapshotHash).toLowerCase() : null,
        boundSessionId: boundSessionId || null,
        boundChallengeHash: boundChallengeHash ? String(boundChallengeHash).toLowerCase() : null,
        createdAtMs: nowMs,
        expiresAtMs: nowMs + ttlMs,
        usedAtMs: null,
        usedAction: null,
        usedTargetId: null
      };
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(uid)}`;
        const credPath = expectedSecurityEpoch !== null && authMethod === "WEBAUTHN_PASSKEY"
          ? `secureIdWebAuthnCredentials/${encodeSegment(credentialId)}` : null;
        const docs = await getDocsBatch([docPath, profilePath, credPath].filter(Boolean), tx);
        const existing = docs.get(docPath);
        if (existing) throw new Error("STRONG_AUTH_GRANT_EXISTS");
        const profile = docs.get(profilePath);
        const securityEpoch = currentSecurityEpoch(profile);
        if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
        if (credPath) {
          const credential = docs.get(credPath);
          if (!credential?.active || credential.uid !== uid) throw new Error("UNKNOWN_OR_REVOKED_CREDENTIAL");
          requireCurrentSecurityEpoch(credential, profile);
        }
        const issuedRecord = { ...record, securityEpoch };
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(issuedRecord)
              },
              currentDocument: { exists: false }
            }
          ],
          result: issuedRecord
        };
      });
    },

    async saveWebAuthnChallenge(challengeId, record) {
      const docPath = `secureIdWebAuthnChallenges/${encodeSegment(challengeId)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (existing) throw new Error("CHALLENGE_ALREADY_EXISTS");
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(record)
              },
              currentDocument: { exists: false }
            }
          ],
          result: record
        };
      });
    },
    async consumeWebAuthnChallenge(challengeId) {
      const docPath = `secureIdWebAuthnChallenges/${encodeSegment(challengeId)}`;
      return runInTransaction(async (tx) => {
        const doc = await getDoc(docPath, tx);
        if (!doc) return { writes: [], result: null };
        return {
          writes: [{ delete: `${dbPath}/${docPath}` }],
          result: doc
        };
      });
    },
    async listUserCredentials(uid, includeRevoked = false) {
      const filters = [
        { fieldFilter: { field: { fieldPath: "uid" }, op: "EQUAL", value: { stringValue: uid } } }
      ];
      if (!includeRevoked) {
        filters.push({
          fieldFilter: { field: { fieldPath: "active" }, op: "EQUAL", value: { booleanValue: true } }
        });
      }
      const credentials = await runQuery({
        from: [{ collectionId: "secureIdWebAuthnCredentials" }],
        where: { compositeFilter: { op: "AND", filters } }
      });
      const profile = await getDoc(`users/${encodeSegment(uid)}`);
      return credentials.map((credential) => {
        try { requireCurrentSecurityEpoch(credential, profile); return credential; }
        catch { return { ...credential, active: false }; }
      }).filter((credential) => includeRevoked || credential.active);
    },
    async getCredential(credentialId) {
      const credential = await getDoc(`secureIdWebAuthnCredentials/${encodeSegment(credentialId)}`);
      if (!credential) return null;
      try { requireCurrentSecurityEpoch(credential, await getDoc(`users/${encodeSegment(credential.uid)}`)); return credential; }
      catch { return { ...credential, active: false }; }
    },
    async saveCredential(record, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const docPath = `secureIdWebAuthnCredentials/${encodeSegment(record.credentialId)}`;
      const ownerCredPath = `users/${encodeSegment(record.uid)}/securityCredentials/${encodeSegment(record.credentialId)}`;
      const ownerMeta = {
        uid: record.uid,
        label: record.label,
        mode: "FIDO2_RP_CONFIGURED",
        rpId: String(record.rpId || ""),
        publicKeyFingerprint: String(record.publicKeyFingerprint || ""),
        deviceName: record.credentialDeviceType === "singleDevice" ? "FIDO2 Hardware Bound" : "FIDO2 Passkey",
        hardwareBacking: "UNKNOWN",
        active: Boolean(record.active),
        createdAtMs: Number(record.createdAtMs || 0),
        lastUsedAtMs: Number(record.lastUsedAtMs || 0),
        ...(record.revokedAtMs ? { revokedAtMs: Number(record.revokedAtMs) } : {})
      };
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(record.uid)}`;
        const docs = await getDocsBatch([docPath, profilePath], tx);
        const existing = docs.get(docPath);
        const profile = docs.get(profilePath);
        const securityEpoch = currentSecurityEpoch(profile);
        const factorVersion = currentFactorVersion(profile);
        if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
        if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
        if (existing && !constantTimeEqualStr(existing.uid, record.uid)) {
          throw new Error("CREDENTIAL_OWNERSHIP_CONFLICT");
        }
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields({ ...record, securityEpoch })
              }
            },
            {
              update: {
                name: `${dbPath}/${ownerCredPath}`,
                fields: toFirestoreFields({ ...ownerMeta, securityEpoch })
              }
            },
            {
              update: { name: `${dbPath}/${profilePath}`, fields: toFirestoreFields({ securityFactorVersion: factorVersion + 1 }) },
              updateMask: { fieldPaths: ["securityFactorVersion"] }
            }
          ],
          result: record
        };
      });
    },
    async updateCredentialUsage(credentialId, uidOrSignCount, maybeSignCount, maybeLastUsedAtMs) {
      const uid = typeof uidOrSignCount === "string" ? uidOrSignCount : null;
      const signCount = uid !== null ? maybeSignCount : uidOrSignCount;
      const lastUsedAtMs = uid !== null ? maybeLastUsedAtMs : maybeSignCount;
      const docPath = `secureIdWebAuthnCredentials/${encodeSegment(credentialId)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (!existing || !existing.active) throw new Error("UNKNOWN_OR_REVOKED_CREDENTIAL");
        requireCurrentSecurityEpoch(existing, await getDoc(`users/${encodeSegment(existing.uid)}`, tx));
        if (uid !== null && !constantTimeEqualStr(existing.uid, uid)) {
          throw new Error("CREDENTIAL_OWNERSHIP_CONFLICT");
        }
        if (!existing.backupEligible && signCount > 0 && signCount <= Number(existing.signCount || 0)) {
          throw new Error("WEBAUTHN_COUNTER_REGRESSION");
        }
        const updated = { ...existing, signCount, lastUsedAtMs };
        delete updated.__docId;
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(updated)
              },
              currentDocument: { exists: true }
            }
          ],
          result: updated
        };
      });
    },
    async renameCredential(credentialId, uid, label, nowMs) {
      const docPath = `secureIdWebAuthnCredentials/${encodeSegment(credentialId)}`;
      const ownerCredPath = `users/${encodeSegment(uid)}/securityCredentials/${encodeSegment(credentialId)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (!existing || !constantTimeEqualStr(existing.uid, uid)) {
          return { writes: [], result: null };
        }
        const updated = { ...existing, label, updatedAtMs: nowMs };
        delete updated.__docId;
        const ownerMeta = {
          uid,
          securityEpoch: Number(existing.securityEpoch ?? 0),
          label,
          mode: "FIDO2_RP_CONFIGURED",
          rpId: String(existing.rpId || ""),
          publicKeyFingerprint: String(existing.publicKeyFingerprint || ""),
          deviceName: existing.credentialDeviceType === "singleDevice" ? "FIDO2 Hardware Bound" : "FIDO2 Passkey",
          hardwareBacking: "UNKNOWN",
          active: Boolean(existing.active),
          createdAtMs: Number(existing.createdAtMs || nowMs),
          lastUsedAtMs: Number(existing.lastUsedAtMs || nowMs),
          ...(existing.revokedAtMs ? { revokedAtMs: Number(existing.revokedAtMs) } : {})
        };
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(updated)
              },
              currentDocument: { exists: true }
            },
            {
              update: {
                name: `${dbPath}/${ownerCredPath}`,
                fields: toFirestoreFields(ownerMeta)
              }
            }
          ],
          result: updated
        };
      });
    },
    async revokeCredential(credentialId, uid, nowMs) {
      const docPath = `secureIdWebAuthnCredentials/${encodeSegment(credentialId)}`;
      const ownerCredPath = `users/${encodeSegment(uid)}/securityCredentials/${encodeSegment(credentialId)}`;
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(uid)}`;
        const docs = await getDocsBatch([docPath, profilePath], tx);
        const existing = docs.get(docPath);
        if (!existing || !constantTimeEqualStr(existing.uid, uid)) {
          return { writes: [], result: null };
        }
        const revokedAtMs = existing.revokedAtMs || nowMs;
        const updated = {
          ...existing,
          active: false,
          revokedAtMs
        };
        delete updated.__docId;
        const ownerMeta = {
          uid,
          securityEpoch: Number(existing.securityEpoch ?? 0),
          label: String(existing.label || "Passkey"),
          mode: "FIDO2_RP_CONFIGURED",
          rpId: String(existing.rpId || ""),
          publicKeyFingerprint: String(existing.publicKeyFingerprint || ""),
          deviceName: existing.credentialDeviceType === "singleDevice" ? "FIDO2 Hardware Bound" : "FIDO2 Passkey",
          hardwareBacking: "UNKNOWN",
          active: false,
          createdAtMs: Number(existing.createdAtMs || nowMs),
          lastUsedAtMs: Number(existing.lastUsedAtMs || nowMs),
          revokedAtMs
        };
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(updated)
              },
              currentDocument: { exists: true }
            },
            {
              update: {
                name: `${dbPath}/${ownerCredPath}`,
                fields: toFirestoreFields(ownerMeta)
              }
            },
            ...(existing.active ? [{
              update: { name: `${dbPath}/${profilePath}`, fields: toFirestoreFields({ securityFactorVersion: currentFactorVersion(docs.get(profilePath)) + 1 }) },
              updateMask: { fieldPaths: ["securityFactorVersion"] }
            }] : [])
          ],
          result: updated
        };
      });
    },

    async getTotpState(uid) {
      const state = await getDoc(`secureIdServerTotp/${encodeSegment(uid)}`);
      if (!state) return null;
      const profile = await getDoc(`users/${encodeSegment(uid)}`);
      try { requireCurrentSecurityEpoch(state, profile); return state; }
      catch { return null; }
    },
    async saveTotpState(uid, state, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const docPath = `secureIdServerTotp/${encodeSegment(uid)}`;
      const profilePath = `users/${encodeSegment(uid)}`;
      return runInTransaction(async (tx) => {
        const profile = await getDoc(profilePath, tx);
        const securityEpoch = currentSecurityEpoch(profile);
        const factorVersion = currentFactorVersion(profile);
        if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
        if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
        const next = { ...state, pendingSecurityEpoch: securityEpoch, pendingFactorVersion: factorVersion };
        return { writes: [{ update: { name: `${dbPath}/${docPath}`, fields: toFirestoreFields(next) } }], result: next };
      });
    },
    async deleteTotpState(uid) {
      return deleteDoc(`secureIdServerTotp/${encodeSegment(uid)}`);
    },
    async confirmTotpTransaction(uid, confirmFn, nowMs, grantParams = null) {
      const docPath = `secureIdServerTotp/${encodeSegment(uid)}`;
      const ownerRecPath = `users/${encodeSegment(uid)}/recoveryState/config`;
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(uid)}`;
        const docs = await getDocsBatch([docPath, profilePath], tx);
        const state = docs.get(docPath);
        const profile = docs.get(profilePath);
        const securityEpoch = currentSecurityEpoch(profile);
        const factorVersion = currentFactorVersion(profile);
        if (Number(state?.pendingSecurityEpoch ?? 0) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
        if (Number(state?.pendingFactorVersion ?? 0) !== factorVersion) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
        const res = await confirmFn(state);
        if (!res.ok) return { writes: [], result: res };
        const extraWrites = [];
        if (grantParams) {
          const { grantWrite } = await loadAndValidateGrantInTx(tx, grantParams);
          extraWrites.push(grantWrite);
        }
        const next = {
          uid,
          enabled: true,
          securityEpoch,
          activeEncrypted: state.pendingEncrypted,
          lastUsedStep: res.matchedStep,
          pendingEncrypted: null,
          pendingExpiresAtMs: null,
          configuredAtMs: nowMs,
          updatedAtMs: nowMs
        };
        const ownerPatch = {
          uid,
          totpEnabled: true,
          totpIssuer: "EgyCloudSecureID",
          totpAccountLabel: String(res.totpAccountLabel || uid).slice(0, 120),
          totpSecretFingerprint: String(res.totpSecretFingerprint || "").slice(0, 128),
          totpConfiguredAtMs: nowMs,
          totpServerBacked: true
        };
        return {
          writes: [
            ...extraWrites,
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(next)
              }
            },
            {
              update: {
                name: `${dbPath}/${ownerRecPath}`,
                fields: toFirestoreFields(ownerPatch)
              },
              updateMask: {
                fieldPaths: [
                  "uid",
                  "totpEnabled",
                  "totpIssuer",
                  "totpAccountLabel",
                  "totpSecretFingerprint",
                  "totpConfiguredAtMs",
                  "totpServerBacked"
                ]
              }
            },
            {
              update: { name: `${dbPath}/${profilePath}`, fields: toFirestoreFields({ securityFactorVersion: factorVersion + 1 }) },
              updateMask: { fieldPaths: ["securityFactorVersion"] }
            }
          ],
          result: { ok: true, state: next, matchedStep: res.matchedStep }
        };
      });
    },
    async verifyTotpTransaction(uid, verifyFn, nowMs, grantSpec) {
      const docPath = `secureIdServerTotp/${encodeSegment(uid)}`;
      const grantPath = `secureIdStrongAuthGrants/${encodeSegment(grantSpec?.grantId)}`;
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(uid)}`;
        const docs = await getDocsBatch([docPath, profilePath], tx);
        const state = docs.get(docPath);
        const profile = docs.get(profilePath);
        if (state) requireCurrentSecurityEpoch(state, profile);
        const grant = makeIssuedGrantRecord(uid, grantSpec?.grantId, grantSpec?.binding, nowMs, "SERVER_TOTP", currentSecurityEpoch(profile));
        const res = await verifyFn(state);
        if (!res.ok) return { writes: [], result: res };
        const next = { ...state, lastUsedStep: res.matchedStep, updatedAtMs: nowMs };
        delete next.__docId;
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(next)
              },
              currentDocument: { exists: true }
            },
            {
              update: { name: `${dbPath}/${grantPath}`, fields: toFirestoreFields(grant) },
              currentDocument: { exists: false }
            }
          ],
          result: { ok: true, state: next, matchedStep: res.matchedStep, grant }
        };
      }, { maxRetries: 5 });
    },
    async disableTotpTransaction(uid, verifyFn, grantParams = null) {
      const docPath = `secureIdServerTotp/${encodeSegment(uid)}`;
      const ownerRecPath = `users/${encodeSegment(uid)}/recoveryState/config`;
      return runInTransaction(async (tx) => {
        const docs = await getDocsBatch([docPath, `users/${encodeSegment(uid)}`], tx);
        const state = docs.get(docPath);
        if (!state?.enabled || !state?.activeEncrypted) {
          return { writes: [], result: { ok: true, alreadyDisabled: true } };
        }
        requireCurrentSecurityEpoch(state, docs.get(`users/${encodeSegment(uid)}`));
        const res = await verifyFn(state);
        if (!res.ok) return { writes: [], result: res };
        const extraWrites = [];
        if (grantParams) {
          const { grantWrite } = await loadAndValidateGrantInTx(tx, grantParams);
          extraWrites.push(grantWrite);
        }
        return {
          writes: [
            ...extraWrites,
            { delete: `${dbPath}/${docPath}` },
            {
              update: {
                name: `${dbPath}/${ownerRecPath}`,
                fields: toFirestoreFields({
                  uid,
                  totpEnabled: false,
                  totpSecretFingerprint: "",
                  totpServerBacked: false
                })
              },
              updateMask: {
                fieldPaths: ["uid", "totpEnabled", "totpSecretFingerprint", "totpServerBacked"]
              }
            },
            {
              update: { name: `${dbPath}/users/${encodeSegment(uid)}`, fields: toFirestoreFields({ securityFactorVersion: currentFactorVersion(docs.get(`users/${encodeSegment(uid)}`)) + 1 }) },
              updateMask: { fieldPaths: ["securityFactorVersion"] }
            }
          ],
          result: { ok: true }
        };
      });
    },

    async getRecoveryState(uid) {
      return getDoc(`secureIdServerRecovery/${encodeSegment(uid)}`);
    },
    async saveRecoveryState(uid, state, { expectedSecurityEpoch = null, expectedFactorVersion = null } = {}) {
      const recoveryPath = `secureIdServerRecovery/${encodeSegment(uid)}`;
      const profilePath = `users/${encodeSegment(uid)}`;
      const ownerRecPath = `users/${encodeSegment(uid)}/recoveryState/config`;
      const maskedEntries = (state.codes || []).map((c, idx) => ({
        codeId: `srv_${Number(state.generatedAtMs || 0)}_${idx + 1}`,
        salt: "server",
        hashHex: "server_hmac",
        used: Boolean(c.usedAtMs),
        ...(c.usedAtMs ? { usedAtMs: c.usedAtMs } : {})
      }));
      return runInTransaction(async (tx) => {
        const profile = await getDoc(profilePath, tx);
        const securityEpoch = currentSecurityEpoch(profile);
        if (expectedSecurityEpoch !== null && Number(expectedSecurityEpoch) !== securityEpoch) throw new Error("STRONG_AUTH_SECURITY_EPOCH_STALE");
        if (expectedFactorVersion !== null && Number(expectedFactorVersion) !== currentFactorVersion(profile)) throw new Error("STRONG_AUTH_FACTOR_STATE_STALE");
        const ownerPatch = { uid, recoveryServerBacked: true, recoveryCodeHashes: maskedEntries,
          lastGeneratedAtMs: Number(state.generatedAtMs || 0) };
        return { writes: [
          { update: { name: `${dbPath}/${recoveryPath}`, fields: toFirestoreFields({ ...state, securityEpoch }) } },
          { update: { name: `${dbPath}/${ownerRecPath}`, fields: toFirestoreFields(ownerPatch) },
            updateMask: { fieldPaths: Object.keys(ownerPatch) } }
        ], result: state };
      });
    },
    async consumeMatchingRecoveryCode(uid, candidateVerifierFn, nowMs, grantSpec) {
      const docPath = `secureIdServerRecovery/${encodeSegment(uid)}`;
      const ownerRecPath = `users/${encodeSegment(uid)}/recoveryState/config`;
      const grantPath = `secureIdStrongAuthGrants/${encodeSegment(grantSpec?.grantId)}`;
      return runInTransaction(async (tx) => {
        const profilePath = `users/${encodeSegment(uid)}`;
        const docs = await getDocsBatch([docPath, profilePath], tx);
        const current = docs.get(docPath);
        if (!current || !Array.isArray(current.codes)) {
          return { writes: [], result: { ok: false, reason: "NOT_CONFIGURED" } };
        }
        const profile = docs.get(profilePath);
        requireCurrentSecurityEpoch(current, profile);
        const grant = makeIssuedGrantRecord(uid, grantSpec?.grantId, grantSpec?.binding, nowMs, "RECOVERY_CODE", currentSecurityEpoch(profile));
        for (let i = 0; i < current.codes.length; i++) {
          const entry = current.codes[i];
          if (entry.usedAtMs) continue;
          const matched = await candidateVerifierFn(entry);
          if (matched) {
            const updatedCodes = current.codes.map((c, idx) =>
              idx === i ? { ...c, usedAtMs: nowMs } : c
            );
            const nextDoc = { ...current, codes: updatedCodes };
            delete nextDoc.__docId;
            const remainingCount = updatedCodes.filter((c) => !c.usedAtMs).length;
            const maskedEntries = updatedCodes.map((c, idx) => ({
              codeId: `srv_${Number(current.generatedAtMs || 0)}_${idx + 1}`,
              salt: "server",
              hashHex: "server_hmac",
              used: Boolean(c.usedAtMs),
              ...(c.usedAtMs ? { usedAtMs: c.usedAtMs } : {})
            }));
            return {
              writes: [
                {
                  update: {
                    name: `${dbPath}/${docPath}`,
                    fields: toFirestoreFields(nextDoc)
                  },
                  currentDocument: { exists: true }
                },
                {
                  update: {
                    name: `${dbPath}/${ownerRecPath}`,
                    fields: toFirestoreFields({
                      uid,
                      recoveryServerBacked: true,
                      recoveryCodeHashes: maskedEntries
                    })
                  },
                  updateMask: {
                    fieldPaths: ["uid", "recoveryServerBacked", "recoveryCodeHashes"]
                  }
                },
                {
                  update: {
                    name: `${dbPath}/${grantPath}`,
                    fields: toFirestoreFields(grant)
                  },
                  currentDocument: { exists: false }
                }
              ],
              result: { ok: true, remainingCount, grant }
            };
          }
        }
        return { writes: [], result: { ok: false, reason: "INVALID_OR_USED_CODE" } };
      }, { maxRetries: 5 });
    },

    async executeRecoveryFactorResetTransaction(
      uid,
      { verifyPrimaryFn, verifySecondaryFn, nowMs, holdDurationMs = 24 * 60 * 60 * 1000 }
    ) {
      const uSeg = encodeSegment(uid);
      const recPath = `secureIdServerRecovery/${uSeg}`;
      const ownerRecPath = `users/${uSeg}/recoveryState/config`;
      const totpPath = `secureIdServerTotp/${uSeg}`;
      const userPath = `users/${uSeg}`;
      const activeCreds = await runQuery({
        from: [{ collectionId: "secureIdWebAuthnCredentials" }],
        where: {
          compositeFilter: {
            op: "AND",
            filters: [
              { fieldFilter: { field: { fieldPath: "uid" }, op: "EQUAL", value: { stringValue: uid } } },
              { fieldFilter: { field: { fieldPath: "active" }, op: "EQUAL", value: { booleanValue: true } } }
            ]
          }
        }
      });

      return runInTransaction(async (tx) => {
        const docs = await getDocsBatch([recPath, userPath], tx);
        const current = docs.get(recPath);
        if (!current || !Array.isArray(current.codes)) {
          return { writes: [], result: { ok: false, reason: "RECOVERY_NOT_CONFIGURED", httpStatus: 400 } };
        }
        const profile = docs.get(userPath);
        const securityEpoch = currentSecurityEpoch(profile);
        requireCurrentSecurityEpoch(current, profile);
        const unusedIndices = [];
        for (let i = 0; i < current.codes.length; i++) {
          if (!current.codes[i].usedAtMs) unusedIndices.push(i);
        }
        if (unusedIndices.length < 2) {
          return { writes: [], result: { ok: false, reason: "INSUFFICIENT_RECOVERY_CODES_FOR_RESET", httpStatus: 403 } };
        }

        let primaryIdx = -1;
        for (const idx of unusedIndices) {
          if (await verifyPrimaryFn(current.codes[idx])) {
            primaryIdx = idx;
            break;
          }
        }
        if (primaryIdx < 0) {
          return { writes: [], result: { ok: false, reason: "INVALID_OR_USED_RECOVERY_CODE", httpStatus: 403 } };
        }

        let secondaryIdx = -1;
        for (const idx of unusedIndices) {
          if (idx === primaryIdx) continue;
          if (await verifySecondaryFn(current.codes[idx])) {
            secondaryIdx = idx;
            break;
          }
        }
        if (secondaryIdx < 0) {
          return { writes: [], result: { ok: false, reason: "DISTINCT_SECOND_RECOVERY_CODE_REQUIRED", httpStatus: 403 } };
        }

        const updatedCodes = current.codes.map((c, idx) =>
          idx === primaryIdx || idx === secondaryIdx ? { ...c, usedAtMs: nowMs } : c
        );
        const nextRecDoc = { ...current, codes: updatedCodes, securityEpoch: securityEpoch + 1 };
        delete nextRecDoc.__docId;

        const maskedEntries = updatedCodes.map((c, idx) => ({
          codeId: `srv_${Number(current.generatedAtMs || 0)}_${idx + 1}`,
          salt: "server",
          hashHex: "server_hmac",
          used: Boolean(c.usedAtMs),
          ...(c.usedAtMs ? { usedAtMs: c.usedAtMs } : {})
        }));

        const writes = [
          {
            update: {
              name: `${dbPath}/${recPath}`,
              fields: toFirestoreFields(nextRecDoc)
            },
            currentDocument: { exists: true }
          },
          {
            update: {
              name: `${dbPath}/${ownerRecPath}`,
              fields: toFirestoreFields({
                uid,
                recoveryServerBacked: true,
                recoveryCodeHashes: maskedEntries,
                totpEnabled: false,
                totpSecretFingerprint: "",
                totpServerBacked: false
              })
            },
            updateMask: {
              fieldPaths: [
                "uid",
                "recoveryServerBacked",
                "recoveryCodeHashes",
                "totpEnabled",
                "totpSecretFingerprint",
                "totpServerBacked"
              ]
            }
          }
        ];

        const existingTotp = await getDoc(totpPath, tx);
        const totpDisabled = Boolean(existingTotp?.enabled);
        if (existingTotp) {
          writes.push({ delete: `${dbPath}/${totpPath}` });
        }

        let revokedCredentialCount = 0;
        for (const listed of activeCreds) {
          const cid = listed.credentialId || listed.__docId;
          if (!cid) continue;
          const credPath = `secureIdWebAuthnCredentials/${encodeSegment(cid)}`;
          const ownerCredPath = `users/${uSeg}/securityCredentials/${encodeSegment(cid)}`;
          const curCred = await getDoc(credPath, tx);
          if (!curCred || !constantTimeEqualStr(curCred.uid, uid) || !curCred.active) continue;
          const cleanCred = {
            ...curCred,
            active: false,
            revokedAtMs: curCred.revokedAtMs || nowMs,
            revokedReason: "RECOVERY_FACTOR_RESET"
          };
          delete cleanCred.__docId;
          writes.push(
            {
              update: {
                name: `${dbPath}/${credPath}`,
                fields: toFirestoreFields(cleanCred)
              },
              currentDocument: { exists: true }
            },
            {
              update: {
                name: `${dbPath}/${ownerCredPath}`,
                fields: toFirestoreFields({
                  uid,
                  securityEpoch: Number(curCred.securityEpoch ?? 0),
                  label: String(curCred.label || "Passkey"),
                  mode: "FIDO2_RP_CONFIGURED",
                  rpId: String(curCred.rpId || ""),
                  publicKeyFingerprint: String(curCred.publicKeyFingerprint || ""),
                  deviceName: curCred.credentialDeviceType === "singleDevice" ? "FIDO2 Hardware Bound" : "FIDO2 Passkey",
                  hardwareBacking: "UNKNOWN",
                  active: false,
                  createdAtMs: Number(curCred.createdAtMs || nowMs),
                  lastUsedAtMs: Number(curCred.lastUsedAtMs || nowMs),
                  revokedAtMs: cleanCred.revokedAtMs
                })
              }
            }
          );
          revokedCredentialCount++;
        }

        const recoveryHoldUntilMs = nowMs + holdDurationMs;
        writes.push({
          update: {
            name: `${dbPath}/${userPath}`,
            fields: toFirestoreFields({
              securityEpoch: securityEpoch + 1,
              securityFactorVersion: currentFactorVersion(profile) + 1,
              recoveryHoldUntilMs,
              lastRecoveryResetAtMs: nowMs
            })
          },
          updateMask: {
            fieldPaths: ["securityEpoch", "securityFactorVersion", "recoveryHoldUntilMs", "lastRecoveryResetAtMs"]
          }
        });

        const auditId = `rec_reset_${nowMs}`;
        writes.push({
          update: {
            name: `${dbPath}/users/${uSeg}/trustedSecurityAudit/${encodeSegment(auditId)}`,
            fields: toFirestoreFields({
              uid,
              eventType: "RECOVERY_FACTOR_RESET_EXECUTED",
              category: "DEVICE_CREDENTIAL_AUTHENTICATION",
              titleAr: "إعادة تعيين عوامل الأمان عبر الاسترداد (تجميد توقيع 24 ساعة)",
              detailAr: `تم إلغاء ${revokedCredentialCount} مفتاح مرور وتعطيل TOTP وتفعيل مهلة أمان 24 ساعة قبل أي توقيع جديد.`,
              severity: "CRITICAL",
              trustSource: "SERVER_TRUSTED",
              createdAtMs: nowMs,
              createdAt: { __firestoreTimestampMs: nowMs }
            })
          }
        });

        return {
          writes,
          result: {
            ok: true,
            revokedCredentialCount,
            totpDisabled,
            remainingRecoveryCount: updatedCodes.filter((c) => !c.usedAtMs).length,
            recoveryHoldUntilMs
          }
        };
      });
    },

    async checkAndIncrementRateLimit(bucketKey, limit, windowMs, nowMs) {
      const docPath = `secureIdRateLimits/${encodeSegment(bucketKey)}`;
      if (bucketKey.startsWith("totp:")) return incrementTotpCounter(docPath, limit, windowMs, nowMs);
      return runInTransaction(
        async (tx) => {
          const existing = await getDoc(docPath, tx);
          let next;
          let allowed = true;
          if (!existing || nowMs >= existing.resetAtMs) {
            next = { count: 1, resetAtMs: nowMs + windowMs };
          } else if (existing.count >= limit) {
            allowed = false;
            return {
              writes: [],
              result: { allowed: false, remaining: 0, resetAtMs: existing.resetAtMs }
            };
          } else {
            next = { count: existing.count + 1, resetAtMs: existing.resetAtMs };
          }
          return {
            writes: [
              {
                update: {
                  name: `${dbPath}/${docPath}`,
                  fields: toFirestoreFields(next)
                }
              }
            ],
            result: { allowed, remaining: Math.max(0, limit - next.count), resetAtMs: next.resetAtMs }
          };
        },
        // Spread retries for callers sharing one counter without increasing
        // the transaction count or changing the rate limit.
        { maxRetries: 2, retrySpreadMs: 350 }
      );
    },
    async resetRateLimit(bucketKey, { maxRetries = 8 } = {}) {
      const docPath = `secureIdRateLimits/${encodeSegment(bucketKey)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (!existing) return { writes: [], result: null };
        return {
          writes: [{ delete: `${dbPath}/${docPath}` }],
          result: true
        };
      }, { maxRetries });
    },

    async getUserProfile(uid) {
      return getDoc(`users/${encodeSegment(uid)}`);
    },
    async findUsersByDocumentDigest(digestHash) {
      const clean = String(digestHash || "").trim().toLowerCase();
      if (!clean) return [];
      const rows = await runQuery({
        from: [{ collectionId: "users" }],
        where: {
          fieldFilter: {
            field: { fieldPath: "identityDocumentDigest" },
            op: "EQUAL",
            value: { stringValue: clean }
          }
        },
        limit: 5
      });
      return rows.map((r) => ({ uid: r.userId || r.__docId, ...r }));
    },
    async saveUserIdentityVerification(uid, fields) {
      return mergeDoc(`users/${encodeSegment(uid)}`, fields);
    },

    async getContract(contractId) {
      return getDoc(`contracts/${encodeSegment(contractId)}`);
    },
    async joinContractByInvite({ inviteCode, uid, nowMs, principal }) {
      const invitePath = `invites/${encodeSegment(inviteCode)}`;
      return runInTransaction(async (tx) => {
        const invite = await getDoc(invitePath, tx);
        // Validate the document id before using it as a REST path. Do not let
        // arbitrary client-created invite fields address other collections.
        if (!invite || typeof invite.contractId !== "string" ||
            !/^[A-Za-z0-9_-]{1,128}$/.test(invite.contractId)) {
          throw new Error("INVITE_INVALID_OR_UNAVAILABLE");
        }
        const contractPath = `contracts/${encodeSegment(invite.contractId)}`;
        const contract = await getDoc(contractPath, tx);
        const result = validateInviteForJoin(invite, contract, inviteCode, uid, principal);
        if (result.alreadyMember) return { writes: [], result };
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${contractPath}`,
                fields: toFirestoreFields({
                  memberUids: [...contract.memberUids, uid],
                  status: "PENDING_APPROVALS",
                  updatedAt: { __firestoreTimestampMs: nowMs }
                })
              },
              updateMask: { fieldPaths: ["memberUids", "status", "updatedAt"] },
              currentDocument: { exists: true }
            },
            {
              update: {
                name: `${dbPath}/${invitePath}`,
                fields: toFirestoreFields({ status: "CLOSED" })
              },
              updateMask: { fieldPaths: ["status"] },
              currentDocument: { exists: true }
            }
          ],
          result
        };
      }, { maxRetries: 5 });
    },
    async countActiveContractApprovals(contractId, contract, authoritativeHash) {
      if (!contract || !Array.isArray(contract.memberUids)) return 0;
      const version = Math.max(1, Number(contract.version || 1));
      let count = 0;
      for (const mUid of contract.memberUids) {
        const app = await getDoc(`contracts/${encodeSegment(contractId)}/approvals/${encodeSegment(`${mUid}_v${version}`)}`);
        if (app && app.status === "ACTIVE" && constantTimeEqualStr(app.snapshotHash, authoritativeHash)) {
          count++;
        }
      }
      return count;
    },

    async approveContractTransaction({
      contractId,
      uid,
      approverName,
      authMethod,
      strongAuthGrantId = null,
      requireStrongAuthGrant = true,
      expectedSnapshotHash,
      expectedVersion,
      sessionId = null,
      nowMs
    }) {
      const cSeg = encodeSegment(contractId);
      const contractPath = `contracts/${cSeg}`;
      return runInTransaction(async (tx) => {
        const contract = await getDoc(contractPath, tx);
        if (!contract) throw new Error("CONTRACT_NOT_FOUND");
        if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
          throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
        }
        if (!["DRAFT", "PENDING_APPROVALS", "SIGNED"].includes(String(contract.status || ""))) {
          throw new Error("CONTRACT_NOT_APPROVABLE_IN_STATUS");
        }

        const version = Math.max(1, Number(contract.version || 1));
        if (expectedVersion !== undefined && expectedVersion !== null && Number(expectedVersion) !== version) {
          throw new Error("CONTRACT_VERSION_MISMATCH");
        }

        const authoritativeHash =
          typeof contract.terms === "string" && contract.terms.length > 0
            ? await computeCanonicalSnapshotHashV3(contract)
            : String(contract.snapshotHash || "");

        if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
        if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
          throw new Error("CONTRACT_INTEGRITY_MISMATCH");
        }
        if (expectedSnapshotHash && !constantTimeEqualStr(expectedSnapshotHash, authoritativeHash)) {
          throw new Error("EXPECTED_SNAPSHOT_HASH_MISMATCH");
        }

        const userProfile = await getDoc(`users/${encodeSegment(uid)}`, tx);
        assertNoActiveRecoveryHold(userProfile, nowMs);

        const extraWrites = [];
        let resolvedAuthMethod = authMethod;
        if (requireStrongAuthGrant || strongAuthGrantId) {
          const { grant, grantWrite } = await loadAndValidateGrantInTx(tx, {
            grantId: strongAuthGrantId,
            uid,
            action: "CONTRACT_APPROVE",
            targetId: contractId,
            contractVersion: version,
            snapshotHash: authoritativeHash,
            sessionId,
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs
          });
          extraWrites.push(grantWrite);
          resolvedAuthMethod = grant.authMethod;
        }

        const approvalId = `${uid}_v${version}`;
        const approvalDocPath = `${contractPath}/approvals/${encodeSegment(approvalId)}`;
        const approvalPayload = {
          contractId,
          uid,
          approverName,
          snapshotHash: authoritativeHash,
          version,
          attachmentHashes: Array.isArray(contract.attachmentHashes)
            ? [...contract.attachmentHashes].sort()
            : [],
          authMethod: resolvedAuthMethod,
          status: "ACTIVE",
          approvedAtMs: nowMs,
          createdAt: { __firestoreTimestampMs: nowMs }
        };

        let activeApprovalCount = 1;
        for (const mUid of contract.memberUids) {
          if (mUid === uid) continue;
          const peerApp = await getDoc(`${contractPath}/approvals/${encodeSegment(`${mUid}_v${version}`)}`, tx);
          if (peerApp && peerApp.status === "ACTIVE" && constantTimeEqualStr(peerApp.snapshotHash, authoritativeHash)) {
            activeApprovalCount++;
          }
        }

        return {
          writes: [
            ...extraWrites,
            {
              update: {
                name: `${dbPath}/${approvalDocPath}`,
                fields: toFirestoreFields(approvalPayload)
              }
            }
          ],
          result: {
            approval: { approvalId, ...approvalPayload, createdAt: nowMs },
            authoritativeHash,
            version,
            activeApprovalCount,
            contract
          }
        };
      });
    },

    async signContractTransaction({
      contractId,
      uid,
      signerName,
      signerEmail,
      verifiedPhone,
      phoneVerified,
      signatureSvgPath,
      signatureImageBase64,
      signatureHash,
      deviceModel,
      strongAuthGrantId = null,
      requireStrongAuthGrant = true,
      expectedSnapshotHash,
      sessionId = null,
      nowMs
    }) {
      const cSeg = encodeSegment(contractId);
      const contractPath = `contracts/${cSeg}`;
      return runInTransaction(async (tx) => {
        const contract = await getDoc(contractPath, tx);
        if (!contract) throw new Error("CONTRACT_NOT_FOUND");
        if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
          throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
        }
        if (!["DRAFT", "PENDING_APPROVALS", "SIGNED"].includes(String(contract.status || ""))) {
          throw new Error("CONTRACT_NOT_SIGNABLE_IN_STATUS");
        }

        const version = Math.max(1, Number(contract.version || 1));
        const authoritativeHash =
          typeof contract.terms === "string" && contract.terms.length > 0
            ? await computeCanonicalSnapshotHashV3(contract)
            : String(contract.snapshotHash || "");
        if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
        if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
          throw new Error("CONTRACT_INTEGRITY_MISMATCH");
        }
        if (expectedSnapshotHash && !constantTimeEqualStr(expectedSnapshotHash, authoritativeHash)) {
          throw new Error("EXPECTED_SNAPSHOT_HASH_MISMATCH");
        }

        const callerApproval = await getDoc(`${contractPath}/approvals/${encodeSegment(`${uid}_v${version}`)}`, tx);
        if (
          !callerApproval ||
          callerApproval.status !== "ACTIVE" ||
          !constantTimeEqualStr(callerApproval.snapshotHash, authoritativeHash)
        ) {
          throw new Error("APPROVAL_REQUIRED_FOR_CURRENT_VERSION");
        }

        const sigDocPath = `${contractPath}/signatures/${encodeSegment(sigDocIdForVersion(uid, version))}`;
        const existingSig = await getDoc(sigDocPath, tx);
        if (isSignatureValidForVersionAndHash(existingSig, version, authoritativeHash)) {
          throw new Error("ALREADY_SIGNED_BY_USER");
        }

        const profile = await getDoc(`users/${encodeSegment(uid)}`, tx);
        assertNoActiveRecoveryHold(profile, nowMs);

        const extraWrites = [];
        if (requireStrongAuthGrant || strongAuthGrantId) {
          const { grantWrite } = await loadAndValidateGrantInTx(tx, {
            grantId: strongAuthGrantId,
            uid,
            action: "CONTRACT_SIGN",
            targetId: contractId,
            contractVersion: version,
            snapshotHash: authoritativeHash,
            sessionId,
            allowedMethods: CONTRACT_STRONG_AUTH_METHODS,
            nowMs
          });
          extraWrites.push(grantWrite);
        }

        const authoritativeVerStatus =
          profile?.verificationStatus === "manually_reviewed"
            ? "manually_reviewed"
            : "google_verified";
        const authoritativeProofHash =
          authoritativeVerStatus !== "google_verified" ? profile?.verificationIdHash || null : null;

        let validSigCount = 1; // including caller
        let validApprovalCount = 1; // caller checked above
        for (const mUid of contract.memberUids) {
          if (mUid === uid) continue;
          const peerSig = await getDoc(
            `${contractPath}/signatures/${encodeSegment(sigDocIdForVersion(mUid, version))}`,
            tx
          );
          if (isSignatureValidForVersionAndHash(peerSig, version, authoritativeHash)) {
            validSigCount++;
          }
          const peerApp = await getDoc(`${contractPath}/approvals/${encodeSegment(`${mUid}_v${version}`)}`, tx);
          if (peerApp && peerApp.status === "ACTIVE" && constantTimeEqualStr(peerApp.snapshotHash, authoritativeHash)) {
            validApprovalCount++;
          }
        }

        const allSignedAndApproved =
          contract.memberUids.length >= 2 &&
          validSigCount >= contract.memberUids.length &&
          validApprovalCount >= contract.memberUids.length;

        const nextStatus = allSignedAndApproved ? "SIGNED" : "PENDING_APPROVALS";
        const refCode =
          contract.authenticityRefCode ||
          (await generateAuthenticityRefCode(contractId, authoritativeHash));

        // Authoritative signature hash computed strictly on the server
        const serverSignatureHash = await sha256Hex(`${signatureSvgPath}|${authoritativeHash}|v${version}|${uid}`);

        const role = uid === contract.creatorId ? "CREATOR" : "COUNTERPARTY";
        const sigPayload = {
          userId: uid,
          memberUids: contract.memberUids,
          signerName,
          signerEmail,
          ...(verifiedPhone ? { verifiedPhone } : {}),
          phoneVerified: Boolean(phoneVerified && verifiedPhone),
          role,
          signatureSvgPath,
          ...(signatureImageBase64 ? { signatureImageBase64 } : {}),
          signatureHash: serverSignatureHash,
          deviceModel,
          verificationStatus: authoritativeVerStatus,
          ...(authoritativeProofHash ? { verificationProofHash: authoritativeProofHash } : {}),
          contractHashAtSigning: authoritativeHash,
          contractVersion: version,
          acceptedTerms: true,
          signedAt: { __firestoreTimestampMs: nowMs }
        };

        const contractPatch = {
          signatureCount: validSigCount,
          status: nextStatus,
          authenticityRefCode: refCode,
          updatedAt: { __firestoreTimestampMs: nowMs }
        };

        const logId = `srv_sign_${uid}_${nowMs}`;
        const logPayload = {
          actorUid: uid,
          actorName: signerName,
          memberUids: contract.memberUids,
          action: nextStatus === "SIGNED" ? "LOCKED" : "SIGNED",
          summary:
            nextStatus === "SIGNED"
              ? `تم توقيع ${signerName} وقفل العقد بالبصمة الرقمية (تحقق الخادم)`
              : `تم توقيع ${signerName} (بانتظار موافقة وتوقيع الطرف الآخر)`,
          snapshotHash: authoritativeHash,
          deviceInfo: deviceModel,
          trustSource: "SERVER_TRUSTED",
          createdAt: { __firestoreTimestampMs: nowMs }
        };

        return {
          writes: [
            ...extraWrites,
            {
              update: {
                name: `${dbPath}/${sigDocPath}`,
                fields: toFirestoreFields(sigPayload)
              },
              currentDocument: { exists: Boolean(existingSig) }
            },
            {
              update: {
                name: `${dbPath}/${contractPath}`,
                fields: toFirestoreFields(contractPatch)
              },
              updateMask: {
                fieldPaths: ["signatureCount", "status", "authenticityRefCode", "updatedAt"]
              }
            },
            {
              update: {
                name: `${dbPath}/${contractPath}/trustedAuditLogs/${encodeSegment(logId)}`,
                fields: toFirestoreFields(logPayload)
              }
            }
          ],
          result: {
            contract: { ...contract, ...contractPatch, updatedAt: nowMs },
            signature: { ...sigPayload, signedAt: nowMs },
            refCode,
            authoritativeHash,
            version,
            validSigCount,
            validApprovalCount,
            nextStatus
          }
        };
      });
    },

    async completeContractTransaction({ contractId, uid, actorName = "عضو", deviceModel = "Android Device", nowMs }) {
      const cSeg = encodeSegment(contractId);
      const contractPath = `contracts/${cSeg}`;
      return runInTransaction(async (tx) => {
        const contract = await getDoc(contractPath, tx);
        if (!contract) throw new Error("CONTRACT_NOT_FOUND");
        if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
          throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
        }
        if (String(contract.status || "") !== "SIGNED") {
          throw new Error("CONTRACT_NOT_SIGNED");
        }
        const version = Math.max(1, Number(contract.version || 1));
        const authoritativeHash =
          typeof contract.terms === "string" && contract.terms.length > 0
            ? await computeCanonicalSnapshotHashV3(contract)
            : String(contract.snapshotHash || "");
        if (!authoritativeHash) throw new Error("CONTRACT_SNAPSHOT_HASH_MISSING");
        if (contract.snapshotHash && !constantTimeEqualStr(contract.snapshotHash, authoritativeHash)) {
          throw new Error("CONTRACT_INTEGRITY_MISMATCH");
        }
        if (contract.memberUids.length < 2) {
          throw new Error("INSUFFICIENT_PARTIES_FOR_COMPLETION");
        }

        let validSigCount = 0;
        let validApprovalCount = 0;
        for (const mUid of contract.memberUids) {
          const peerSig = await getDoc(
            `${contractPath}/signatures/${encodeSegment(sigDocIdForVersion(mUid, version))}`,
            tx
          );
          if (isSignatureValidForVersionAndHash(peerSig, version, authoritativeHash)) {
            validSigCount++;
          }
          const peerApp = await getDoc(`${contractPath}/approvals/${encodeSegment(`${mUid}_v${version}`)}`, tx);
          if (peerApp && peerApp.status === "ACTIVE" && constantTimeEqualStr(peerApp.snapshotHash, authoritativeHash)) {
            validApprovalCount++;
          }
        }
        if (validSigCount < contract.memberUids.length || validApprovalCount < contract.memberUids.length) {
          throw new Error("SIGNATURES_OR_APPROVALS_INCOMPLETE");
        }

        const refCode =
          contract.authenticityRefCode ||
          (await generateAuthenticityRefCode(contractId, authoritativeHash));

        const contractPatch = {
          status: "COMPLETED",
          signatureCount: validSigCount,
          authenticityRefCode: refCode,
          updatedAt: { __firestoreTimestampMs: nowMs }
        };

        const logId = `srv_complete_${uid}_${nowMs}`;
        const logPayload = {
          actorUid: uid,
          actorName,
          memberUids: contract.memberUids,
          action: "COMPLETED",
          summary: "تم إتمام تنفيذ العقد وإغلاقه نهائيًا (تحقق الخادم)",
          snapshotHash: authoritativeHash,
          deviceInfo: deviceModel,
          trustSource: "SERVER_TRUSTED",
          createdAt: { __firestoreTimestampMs: nowMs }
        };

        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${contractPath}`,
                fields: toFirestoreFields(contractPatch)
              },
              updateMask: {
                fieldPaths: ["status", "signatureCount", "authenticityRefCode", "updatedAt"]
              }
            },
            {
              update: {
                name: `${dbPath}/${contractPath}/trustedAuditLogs/${encodeSegment(logId)}`,
                fields: toFirestoreFields(logPayload)
              }
            }
          ],
          result: {
            contract: { ...contract, ...contractPatch, updatedAt: nowMs },
            refCode,
            authoritativeHash,
            version,
            validSigCount,
            validApprovalCount
          }
        };
      });
    },

    async syncSignatureMembersTransaction({ contractId, uid }) {
      const cSeg = encodeSegment(contractId);
      const contractPath = `contracts/${cSeg}`;
      return runInTransaction(async (tx) => {
        const contract = await getDoc(contractPath, tx);
        if (!contract) throw new Error("CONTRACT_NOT_FOUND");
        if (!Array.isArray(contract.memberUids) || !contract.memberUids.includes(uid)) {
          throw new Error("FORBIDDEN_NOT_CONTRACT_MEMBER");
        }
        const maxVer = Math.max(1, Number(contract.version || 1));
        const writes = [];
        for (const mUid of contract.memberUids) {
          for (let v = 1; v <= maxVer; v++) {
            const sigPath = `${contractPath}/signatures/${encodeSegment(sigDocIdForVersion(mUid, v))}`;
            const sig = await getDoc(sigPath, tx);
            if (sig) {
              const prevMembers = Array.isArray(sig.memberUids) ? sig.memberUids : [];
              if (!contract.memberUids.every((m) => prevMembers.includes(m))) {
                writes.push({
                  update: {
                    name: `${dbPath}/${sigPath}`,
                    fields: toFirestoreFields({ memberUids: contract.memberUids })
                  },
                  updateMask: { fieldPaths: ["memberUids"] }
                });
              }
            }
          }
        }
        return {
          writes,
          result: { updatedCount: writes.length, memberUids: contract.memberUids }
        };
      });
    },

    async saveQrChallenge(challengeHash, doc) {
      const docPath = `qrChallenges/${encodeSegment(challengeHash)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (existing) throw new Error("QR_CHALLENGE_ALREADY_EXISTS");
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(doc)
              },
              currentDocument: { exists: false }
            }
          ],
          result: doc
        };
      });
    },
    async getQrChallenge(challengeHash) {
      return getDoc(`qrChallenges/${encodeSegment(challengeHash)}`);
    },
    async revokeQrChallenge(challengeHash, uid, nowMs) {
      const docPath = `qrChallenges/${encodeSegment(challengeHash)}`;
      return runInTransaction(async (tx) => {
        const existing = await getDoc(docPath, tx);
        if (!existing) throw new Error("QR_NOT_FOUND");
        if (!constantTimeEqualStr(existing.issuerUid, uid)) throw new Error("FORBIDDEN_QR_NOT_ISSUER");
        if (existing.status !== "ACTIVE") throw new Error("QR_NOT_ACTIVE");
        const updated = {
          ...existing,
          status: "REVOKED",
          revokedAtMs: nowMs
        };
        delete updated.__docId;
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(updated)
              },
              currentDocument: { exists: true }
            }
          ],
          result: updated
        };
      });
    },
    async consumeQrChallenge(challengeHash, consumerUid, nowMs, validators = {}) {
      const docPath = `qrChallenges/${encodeSegment(challengeHash)}`;
      const profilePath = validators.requireStrongAuthGrant
        ? `users/${encodeSegment(consumerUid)}`
        : null;
      const grantPath =
        validators.requireStrongAuthGrant && validators.strongAuthGrantId
          ? `secureIdStrongAuthGrants/${encodeSegment(validators.strongAuthGrantId)}`
          : null;
      const batchPaths = [docPath];
      if (profilePath) batchPaths.push(profilePath);
      if (grantPath) batchPaths.push(grantPath);

      return runInTransaction(
        async (tx) => {
          // Batch QR challenge + user profile + strong-auth grant into ONE :batchGet call
          // so each tx attempt uses exactly 3 subrequests (:beginTransaction + :batchGet + :commit).
          const docsByPath = await getDocsBatch(batchPaths, tx);
          const existing = docsByPath.get(docPath) || null;
          if (!existing) throw new Error("QR_NOT_FOUND");
          if (existing.status !== "ACTIVE") throw new Error("QR_NOT_ACTIVE");
          if (nowMs >= existing.expiresAtMs) throw new Error("QR_EXPIRED");
          if (validators.requireSelfOwner && existing.issuerUid !== consumerUid) {
            throw new Error("QR_SESSION_OWNER_MISMATCH");
          }
          if (validators.forbidSelfScan && existing.issuerUid === consumerUid) {
            throw new Error("QR_SELF_SCAN_FORBIDDEN");
          }
          const extraWrites = [];
          if (validators.requireStrongAuthGrant) {
            const consumerProfile = docsByPath.get(profilePath) || null;
            assertNoActiveRecoveryHold(consumerProfile, nowMs);
            if (!grantPath) throw new Error("STRONG_AUTH_GRANT_REQUIRED");
            const grant = docsByPath.get(grantPath) || null;
            const { grantWrite } = buildValidatedGrantUpdate(grant, {
              grantId: validators.strongAuthGrantId,
              uid: consumerUid,
              action: "QR_CONSUME",
              targetId: challengeHash,
              contractVersion: existing.agreementVersion ?? null,
              snapshotHash: existing.agreementSnapshotHash || null,
              sessionId: validators.sessionId || null,
              challengeHash,
              allowedMethods: validators.allowedMethods || null,
              nowMs
            }, consumerProfile);
            extraWrites.push(grantWrite);
          }
          const updated = {
            ...existing,
            status: "CONSUMED",
            consumedAtMs: nowMs,
            consumedByUid: consumerUid
          };
          delete updated.__docId;
          return {
            writes: [
              ...extraWrites,
              {
                update: {
                  name: `${dbPath}/${docPath}`,
                  fields: toFirestoreFields(updated)
                },
                currentDocument: { exists: true }
              }
            ],
            result: updated
          };
        },
        { maxRetries: 6 }
      );
    },

    async getAuthenticityProof(refCode) {
      return getDoc(`agreementAuthenticity/${encodeSegment(refCode)}`);
    },
    async saveAuthenticityProof(refCode, doc) {
      const docPath = `agreementAuthenticity/${encodeSegment(refCode)}`;
      return runInTransaction(async (tx) => {
        const prev = await getDoc(docPath, tx);
        if (prev && (!prev.contractId || prev.contractId !== doc.contractId)) {
          throw new Error("AUTHENTICITY_REFERENCE_CONFLICT");
        }
        if (prev?.revoked && !doc.revoked) {
          throw new Error("AUTHENTICITY_CANNOT_UNREVOKE");
        }
        const history = mergePdfHistory(
          prev?.exportedPdfSha256History,
          doc.exportedPdfSha256History,
          doc.exportedPdfSha256
        );
        const latestPdf = doc.exportedPdfSha256 || history[history.length - 1] || prev?.exportedPdfSha256 || null;
        const merged = {
          ...(prev || {}),
          ...doc,
          exportedPdfSha256: latestPdf,
          exportedPdfSha256History: history
        };
        delete merged.__docId;
        return {
          writes: [
            {
              update: {
                name: `${dbPath}/${docPath}`,
                fields: toFirestoreFields(merged)
              }
            }
          ],
          result: merged
        };
      });
    }
  };
}
