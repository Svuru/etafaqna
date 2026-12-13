# Etafaqna staging security review — 2026-12-13

## Scope and status

Work was performed on the separate source copy on G:. Production and main were not changed during this review. The current reviewed source is work in progress, not production-ready. The latest local changes have not been deployed to staging and have not been verified in Google AI Studio.

GitHub review branch: https://github.com/Svuru/etafaqna/tree/codex/staging-security-wip-2026-12-13  
Last reviewed commit: ce2f191287e418712e56a857cb8f3430301ec19c

## Changes reviewed locally

- Server-side transactional contract joining and verified recipient checks; targeted invitations must match their intended recipient. Client-provided security activity is distinguished from trusted server events, and recovery changes and strong-auth grants are restricted.
- The legacy WhatsApp verifier is disabled by default; staging preview URLs are disabled. The join page avoids reflecting a token.
- PDF authenticity display does not present a member-supplied hash as full proof; conflicting ownership of an authenticity reference is rejected. Public authenticity responses no longer include the contract title, and public direct Firestore reads of authenticity records are denied. Older clients without a configured Worker may lose verification functionality.
- Rules limit attachment mutations after signatures and require parent attachment hash/version updates, but attachment documents and parent snapshots can still be written separately. Actual bytes are not proven by a client-provided hash. Further redesign and testing are required.

## Evidence and limits

- Firestore rules emulator: 24/24 passed on demo-etafaqna-test with latest rules. Some expected-denial paths still hit the rules expression limit.
- Targeted Secure ID Worker tests: 24/24 passed after the public response redaction. The full Worker suite passed 52/52 before that final redaction; it has not been rerun in full afterward.
- Latest Android source has not yet been confirmed by a complete build/test. A previous attempt failed while Google Drive changed Gradle cache files; a retry was started with a separate cache on G:.
- Staging APK dated 2026-12-10 predates the latest source changes. It was installed and launched on an Android 15 emulator; authenticated login and signing were not validated end to end.
- Local staging signing and Worker credentials were encrypted under a different Windows identity and are not currently accessible. Wrangler authentication was unavailable in the current identity. Browser site permissions also blocked Cloudflare and Google AI Studio in this chat.
- Staging Worker and rules deployed on December 10 are older than this source. No claim is made that the new changes are live. Google AI Studio was independently reported to contain earlier changes, not these newest ones.
- Authenticity proof version rollback and race handling require further review; a local in-memory scenario showed a possible version downgrade. An automated safety review flagged a part of that review as potentially risky, so this issue was not resolved or validated end to end.
- The private staging folder on G: synchronizes to Google Drive and must not be shared. Credentials, service configuration, APKs and build caches are excluded from the review branch and source archive.

## Source archive

Etafaqna-staging-source-reviewed-2026-12-13.zip  
SHA-256: cda76e60ebda5b8607e7aa0a97d6c5b7d180b625656232d12c90c77433175bef  
ZIP integrity test passed. A limited pattern-based secret scan passed; it is not proof that every possible secret is absent.

## Remaining work

Finish attachment integrity design and proof version/race review; complete Android build and meaningful authenticated device tests; obtain access to the existing staging credentials or arrange a safe recovery with care for existing signatures; restore explicitly permitted access to the relevant Google AI Studio and Cloudflare sites; deploy and verify only staging after review, then verify the matching source in Google AI Studio. No paid services are authorized.

