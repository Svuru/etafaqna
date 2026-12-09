# Egy Cloud Secure ID — Zero-Cost Relying Party & Authoritative Verification Worker

Zero-cost backend companion for **اتفقنا (Etafaqna)** built on **Cloudflare Workers Free Plan** (100,000 requests/day, 10 ms CPU/invocation, zero SMS/WhatsApp costs, zero Firebase Blaze billing).

## Production Architecture
- **Official WebAuthn RP (`@simplewebauthn/server` v14):** FIDO2 Passkey registration (`ES256`/`RS256`, `UP`/`UV` required, origin + RP ID verification) and assertion verification (synced `0->0` passkey handling + hardware counter rollback protection).
- **Digital Asset Links & Public Verification Page:**
  - `GET /.well-known/assetlinks.json` — Android Passkey + App Links domain association (`workers.dev` supports both).
  - `GET /verify?ref=EC-...&h=...` — Clean Arabic/English non-PII public authenticity verification page for QR codes in exported PDFs.
- **<1 ms CPU Recovery Codes & Encrypted TOTP:**
  - `POST /v1/totp/setup`, `/confirm`, `/verify`, `/disable` — Server-side RFC 6238 TOTP secrets encrypted with AES-256-GCM (`TOTP_ENCRYPTION_KEY`), replay-step locking, and rate-limit lockout.
  - `POST /v1/recovery/generate`, `/consume` — CSPRNG recovery codes hashed with HKDF-peppered + 128-bit per-code salted HMAC-SHA256 (`<1 ms` CPU for all 8 codes).
- **Server-Authoritative Contracts & Identity Integrity:**
  - `POST /v1/contracts/:contractId/approve` — Recomputes canonical snapshot hash v3 server-side and atomically writes deterministic approval `approvals/{uid}_v{version}`.
  - `POST /v1/contracts/:contractId/sign` — Validates canonical snapshot hash, authentic active approval, signature ownership, and only transitions contract to `SIGNED` when all 2+ participants have recorded signatures and active approvals on the same contract version.
  - `POST /v1/identity/status` — Checks duplicate national ID / passport digests across users and computes authoritative `verified_id_selfie` / `pending_review` / `rejected` status + server timestamp.
  - `POST /v1/qr/challenges`, `/v1/qr/challenges/consume` — Single-use hashed QR tokens with membership & self-scan controls.
  - `POST /v1/authenticity/publish`, `GET /v1/authenticity/:refCode`, `POST /v1/authenticity/verify-document` — Supports multi-export `exportedPdfSha256History` without erasing older valid exports and never leaks PII.

## Zero-Cost Deployment Checklist (Owner Action)
1. **Create Least-Privilege GCP Service Account (Spark Free Compatible):**
   - Create a dedicated service account (e.g. `egy-cloud-secure-id-worker@gen-lang-client-0790708955.iam.gserviceaccount.com`) with **ONLY** `roles/datastore.user` (Cloud Datastore User — NEVER Owner or Editor).
2. **Deploy Worker to Free `*.workers.dev`:**
   ```bash
   cd backend/egy-cloud-secure-id
   npm install
   npx wrangler login
   npx wrangler deploy
   ```
   Copy your deployed `https://egy-cloud-secure-id.<your-subdomain>.workers.dev` URL.
3. **Provision Secrets (Windows PowerShell with `RandomNumberGenerator`):**
   ```powershell
   npx wrangler secret put FIREBASE_PROJECT_ID
   npx wrangler secret put FIREBASE_DATABASE_ID
   npx wrangler secret put FIREBASE_CLIENT_EMAIL
   npx wrangler secret put FIREBASE_PRIVATE_KEY
   # Generate independent 256-bit CSPRNG secrets without printing them:
   $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
   $b1 = New-Object byte[] 32; $rng.GetBytes($b1)
   [Convert]::ToBase64String($b1).TrimEnd('=').Replace('+','-').Replace('/','_') | npx wrangler secret put TOTP_ENCRYPTION_KEY
   $b2 = New-Object byte[] 32; $rng.GetBytes($b2)
   [Convert]::ToBase64String($b2).TrimEnd('=').Replace('+','-').Replace('/','_') | npx wrangler secret put RECOVERY_PEPPER
   # APK SHA-256 fingerprint (colon-separated hex):
   npx wrangler secret put ANDROID_APK_SHA256_FINGERPRINT
   # Deployed workers.dev host (e.g. egy-cloud-secure-id.<subdomain>.workers.dev):
   npx wrangler secret put RP_ID
   # Allowed origins (https://<RP_ID>,android:apk-key-hash:<base64url_sha256>):
   npx wrangler secret put RP_ORIGIN
   ```
4. **Deploy Locked Firestore Rules:**
   ```bash
   firebase deploy --only firestore:rules --project gen-lang-client-0790708955
   ```
5. **Build Android App Bound to Your Live Worker:**
   ```bash
   gradle :app:assembleRelease -PsecureIdRpBaseUrl=https://egy-cloud-secure-id.<your-subdomain>.workers.dev
   ```

## Local Tests
```bash
node --test test/*.test.js
```
