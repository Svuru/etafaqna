# Egy Cloud Secure ID — Zero-Cost Relying Party & Authoritative Verification Worker

Zero-cost backend companion for **اتفقنا (Etafaqna)** built on **Cloudflare Workers Free Plan** (100,000 requests/day, 10 ms CPU/invocation, zero SMS/WhatsApp costs, zero Firebase Blaze billing).

## Production Architecture
- **Official WebAuthn RP (`@simplewebauthn/server` v14):** FIDO2 Passkey registration (`ES256`/`RS256`, `UP`/`UV` required, origin + RP ID verification) and assertion verification (synced `0->0` passkey handling + hardware counter rollback protection).
- **Digital Asset Links & Public Verification Page:**
  - `GET /.well-known/assetlinks.json` — Android Passkey + App Links domain association (physical device compatibility must be verified).
  - `GET /verify?ref=EC-...&h=...` — Clean Arabic/English non-PII public authenticity verification page for QR codes in exported PDFs.
- **Recovery Codes & Encrypted TOTP:**
  - `POST /v1/totp/setup`, `/confirm`, `/verify`, `/disable` — Server-side RFC 6238 TOTP secrets encrypted with AES-256-GCM (`TOTP_ENCRYPTION_KEY`), replay-step locking, and rate-limit lockout.
  - `POST /v1/recovery/generate`, `/consume` — CSPRNG recovery codes hashed with HKDF-peppered + 128-bit per-code salted HMAC-SHA256.
- **Server-Authoritative Contracts & Identity Integrity:**
  - `POST /v1/contracts/:contractId/approve` — Recomputes canonical snapshot hash v3 server-side and atomically writes deterministic approval `approvals/{uid}_v{version}`.
  - `POST /v1/contracts/:contractId/sign` — Validates canonical snapshot hash, authentic active approval, signature ownership, and only transitions contract to `SIGNED` when all 2+ participants have recorded signatures and active approvals on the same contract version.
  - `POST /v1/identity/status` — Checks duplicate national ID / passport digests across users and records `pending_review` / `rejected` only; no automatic legal identity verification.
  - `POST /v1/qr/challenges`, `/v1/qr/challenges/consume` — Single-use hashed QR tokens with membership & self-scan controls.
  - `POST /v1/authenticity/publish`, `GET /v1/authenticity/:refCode`, `POST /v1/authenticity/verify-document` — Supports multi-export `exportedPdfSha256History` without erasing older valid exports and never leaks PII.

## Staging-only deployment checklist (owner action)

Production is not approved. Use an isolated staging Firebase project and dedicated staging
Android signing key; do not reuse the production project, database, Android package, or
credentials. Preview URLs must remain disabled in both the root and `[env.staging]` tables.

1. Register the staging package `com.aistudio.etafaqna.rqmxkp.staging` in the isolated
   Firebase project and place its real configuration in
   `app/src/staging/google-services.json` (never commit this file).
2. Prepare a dedicated least-privilege staging service account and configure Worker secrets
   only with `wrangler secret put <NAME> --env staging`. Use the names listed in
   `wrangler.toml`, staging-only project ID and origin/RP ID, and the staging APK certificate.
   Generate the encryption key and recovery pepper once as independent 256-bit random
   values and keep them securely backed up; do not regenerate them on normal redeployments.
3. Set `STAGING_PROJECT_ID` to the real isolated Firebase project ID and
   `STAGING_DATABASE_ID` to `(default)` for the staging database.
   Run from this Worker directory:
   ```bash
   npm ci
   npm run guard:staging
   ```
   Deploy only after explicit approval and with the owner's configured Wrangler CLI:
   `npm run deploy:staging`. Do not use `--env production`.
   Confirm staging secrets and live `/health` independently before testing.
4. Only with explicit owner approval, deploy the staging Firestore rules from the
   repository root with `firebase deploy --config firebase.staging.json --only firestore:rules --project "$STAGING_PROJECT_ID"`
   (POSIX shell syntax). Do not use the production Firebase config.
5. Build the staging Android variant using `:app:assembleStaging`, the real isolated
   staging project/RP URL, `-PstagingOnly=true`, and the dedicated staging signing
   configuration described in `app/build.gradle.kts`. Complete physical two-device
   authentication, QR single-use tests, and persistence checks before production review.

## Local tests

```bash
npm ci
node --test test/secureId.test.js test/inviteJoin.test.js test/recoveryAtomic.test.js test/securityEpoch.test.js test/privacy.test.js test/stagingIsolation.test.js
```

The Firestore concurrency suite requires a running Firestore emulator (default
`127.0.0.1:8085`, demo project `demo-etafaqna-test`); only run it against an emulator,
never production:

```bash
node --test test/firestoreEmulatorConcurrency.test.js
```
