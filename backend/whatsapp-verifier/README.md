> **DEPRECATED — ARCHIVED FOR ROLLBACK REFERENCE ONLY**
>
> Replaced by **Egy Cloud Secure ID** (`backend/egy-cloud-secure-id/`).
> Inbound WhatsApp OTP and Meta WhatsApp Cloud API verification have been decommissioned in the Android application. Previously verified `whatsappVerified` / `phoneVerified` user records are preserved read-only for backward compatibility.

# Egy Cloud WhatsApp Verification Backend (Archived)

Zero-cost inbound ("reverse") WhatsApp phone verification service built for Cloudflare Workers Free Plan + Official Meta WhatsApp Business Cloud API + Firebase Firestore (`ai-studio-android-etafaqna-1cf41f7b-a86d-4141-8bcb-ff47bd517e1b`).

## Architecture
- **No paid SMS / no outbound WhatsApp messages:** Users open `https://wa.me/<business>?text=...` and send a 128-bit single-use token inbound to Egy Cloud's WhatsApp Business number.
- **No Firebase Blaze plan required:** Runs on Cloudflare Workers Free Plan (100,000 requests/day) and authenticates directly to Firestore REST API via a Google Service Account.
- **Security controls:**
  - RS256 Firebase ID Token verification against Google's JWKS.
  - 128-bit CSPRNG challenge tokens stored hashed (`SHA-256`), 5-minute TTL, single-use atomic Firestore preconditions.
  - `X-Hub-Signature-256` HMAC verification over raw request body bytes, WABA ID & `phone_number_id` validation, webhook `message.id` deduplication, exact normalized E.164 sender matching, duplicate phone claim protection, reauthentication check for number changes, and per-UID / per-phone / per-IP rate limiting.

## Local Tests
```bash
node --test test/*.test.js
```

## Deployment Checklist (Owner Setup)
1. Create a Cloudflare Workers free account and install Wrangler (`npm i -g wrangler`).
2. Set server-only secrets (NEVER commit them):
   - `wrangler secret put META_APP_SECRET`
   - `wrangler secret put META_WEBHOOK_VERIFY_TOKEN`
   - `wrangler secret put META_PHONE_NUMBER_ID`
   - `wrangler secret put META_WABA_ID`
   - `wrangler secret put WHATSAPP_BUSINESS_E164`
   - `wrangler secret put FIREBASE_CLIENT_EMAIL`
   - `wrangler secret put FIREBASE_PRIVATE_KEY`
   - `wrangler secret put PHONE_HASH_PEPPER`
3. Deploy: `wrangler deploy`.
4. Configure Meta Developer App -> WhatsApp -> Configuration:
   - Callback URL: `https://<your-worker>.workers.dev/v1/webhook`
   - Verify Token: exact value of `META_WEBHOOK_VERIFY_TOKEN`
   - Subscribe to webhook field: `messages`.
5. Set the public Worker URL in `app/build.gradle.kts` (`WHATSAPP_VERIFIER_BASE_URL`).
