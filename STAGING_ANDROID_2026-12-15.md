# Etafaqna staging Android signing | 2026-12-15

Package `com.aistudio.etafaqna.rqmxkp.staging` uses Firebase project `etafaqna-staging` and `https://egy-cloud-secure-id-staging.miro-7bf.workers.dev`.

The new staging certificate SHA-256 is `55:72:C2:A7:76:21:A0:0A:8F:17:25:72:AB:44:B2:49:92:38:F4:EA:52:C0:11:3F:D8:64:1C:8C:EF:36:2A:FC`. Firebase lists both SHA-1 and SHA-256 for the new and previous staging certificates. The staging Worker lists both certificates in Digital Asset Links.

If the previous staging build is installed, save any unsynced data before uninstalling it. Android cannot install the new APK over the old signature. Remove only the staging app. Sign in again after installation and test a staging invitation and passkey on a device.

Keep the signing key, password and Firebase configuration outside source control and AI Studio. Future staging updates must use the same new signing certificate.
