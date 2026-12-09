import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse
} from "@simplewebauthn/server";
import { cose, decodeCredentialPublicKey } from "@simplewebauthn/server/helpers";
import { fromBase64Url, toBase64Url } from "./crypto.js";

export function buildAssetLinksJson(packageName, sha256Fingerprints) {
  return [
    {
      relation: [
        "delegate_permission/common.handle_all_urls",
        "delegate_permission/common.get_login_creds"
      ],
      target: {
        namespace: "android_app",
        package_name: packageName,
        sha256_cert_fingerprints: sha256Fingerprints.filter(Boolean)
      }
    }
  ];
}

export async function buildRegistrationOptions({
  rpId,
  rpName,
  user,
  challengeBytes,
  excludeCredentialIds = []
}) {
  const userIdBytes = new TextEncoder().encode(user.uid);
  const options = await generateRegistrationOptions({
    rpName,
    rpID: rpId,
    userName: user.email || user.uid,
    userID: userIdBytes,
    userDisplayName: user.displayName || "Etafaqna User",
    challenge: challengeBytes,
    timeout: 120000,
    attestationType: "none",
    excludeCredentials: excludeCredentialIds.map((id) => ({ id })),
    authenticatorSelection: {
      authenticatorAttachment: "platform",
      residentKey: "preferred",
      userVerification: "required"
    },
    supportedAlgorithmIDs: [-7, -257] // ES256, RS256
  });
  return options;
}

export async function buildAuthenticationOptions({
  rpId,
  challengeBytes,
  allowCredentials = []
}) {
  return generateAuthenticationOptions({
    rpID: rpId,
    challenge: challengeBytes,
    timeout: 120000,
    userVerification: "required",
    allowCredentials: allowCredentials.map((c) => ({
      id: typeof c === "string" ? c : c.credentialId,
      ...(typeof c === "object" && Array.isArray(c.transports) && c.transports.length > 0
        ? { transports: c.transports }
        : {})
    }))
  });
}

function normalizeRegistrationPayload(cred) {
  return {
    id: cred.id,
    rawId: cred.rawId || cred.id,
    type: cred.type || "public-key",
    authenticatorAttachment: cred.authenticatorAttachment,
    clientExtensionResults: cred.clientExtensionResults || {},
    response: {
      clientDataJSON: cred.response.clientDataJSON,
      attestationObject: cred.response.attestationObject,
      transports: Array.isArray(cred.response.transports) ? cred.response.transports : ["internal"]
    }
  };
}

function normalizeAssertionPayload(assertion) {
  return {
    id: assertion.id,
    rawId: assertion.rawId || assertion.id,
    type: assertion.type || "public-key",
    authenticatorAttachment: assertion.authenticatorAttachment,
    clientExtensionResults: assertion.clientExtensionResults || {},
    response: {
      clientDataJSON: assertion.response.clientDataJSON,
      authenticatorData: assertion.response.authenticatorData,
      signature: assertion.response.signature,
      userHandle: assertion.response.userHandle
    }
  };
}

function ktyNameFromAlg(alg) {
  if (alg === -7) return "ECDSA_P256";
  if (alg === -257) return "RSA_PKCS1_SHA256";
  if (alg === -8) return "EdDSA";
  return `COSE_${alg}`;
}

export async function verifyRegistrationWithRp({
  credential,
  expectedChallenge,
  expectedOrigins,
  expectedRpId
}) {
  if (!Array.isArray(expectedOrigins) || expectedOrigins.length === 0) {
    throw new Error("WEBAUTHN_ALLOWED_ORIGINS_NOT_CONFIGURED");
  }
  const normalized = normalizeRegistrationPayload(credential);
  const verification = await verifyRegistrationResponse({
    response: normalized,
    expectedChallenge,
    expectedOrigin: expectedOrigins,
    expectedRPID: expectedRpId,
    requireUserPresence: true,
    requireUserVerification: true,
    supportedAlgorithmIDs: [-7, -257]
  });

  if (!verification.verified || !verification.registrationInfo) {
    throw new Error("WEBAUTHN_REGISTRATION_NOT_VERIFIED");
  }

  const info = verification.registrationInfo;
  if (info.credential.id !== credential.id) {
    throw new Error("WEBAUTHN_CREDENTIAL_ID_MISMATCH");
  }

  const decodedPubKey = decodeCredentialPublicKey(info.credential.publicKey);
  const alg = decodedPubKey.get(cose.COSEKEYS.alg);

  return {
    verified: true,
    fmt: info.fmt,
    aaguid: info.aaguid,
    credentialId: info.credential.id,
    publicKeyB64Url: toBase64Url(info.credential.publicKey),
    counter: info.credential.counter,
    transports: info.credential.transports || normalized.response.transports || ["internal"],
    alg,
    ktyName: ktyNameFromAlg(alg),
    credentialDeviceType: info.credentialDeviceType,
    credentialBackedUp: info.credentialBackedUp,
    origin: info.origin,
    rpId: info.rpID || expectedRpId
  };
}

export async function verifyAssertionWithRp({
  assertion,
  expectedChallenge,
  expectedOrigins,
  expectedRpId,
  storedCredential
}) {
  if (!Array.isArray(expectedOrigins) || expectedOrigins.length === 0) {
    throw new Error("WEBAUTHN_ALLOWED_ORIGINS_NOT_CONFIGURED");
  }
  if (!storedCredential?.publicKeyB64Url) {
    throw new Error("CREDENTIAL_MISSING_COSE_PUBLIC_KEY");
  }
  const normalized = normalizeAssertionPayload(assertion);
  const publicKeyBytes = fromBase64Url(storedCredential.publicKeyB64Url);

  const verification = await verifyAuthenticationResponse({
    response: normalized,
    expectedChallenge,
    expectedOrigin: expectedOrigins,
    expectedRPID: expectedRpId,
    requireUserVerification: true,
    credential: {
      id: storedCredential.credentialId,
      publicKey: publicKeyBytes,
      counter: Number(storedCredential.signCount || 0),
      transports: Array.isArray(storedCredential.transports) ? storedCredential.transports : undefined
    }
  });

  if (!verification.verified) {
    throw new Error("INVALID_WEBAUTHN_SIGNATURE");
  }

  return {
    verified: true,
    credentialId: verification.authenticationInfo.credentialID,
    newCounter: verification.authenticationInfo.newCounter,
    syncedZeroCounter:
      Number(storedCredential.signCount || 0) === 0 && verification.authenticationInfo.newCounter === 0,
    credentialDeviceType: verification.authenticationInfo.credentialDeviceType,
    credentialBackedUp: verification.authenticationInfo.credentialBackedUp,
    origin: verification.authenticationInfo.origin,
    rpId: verification.authenticationInfo.rpID
  };
}
