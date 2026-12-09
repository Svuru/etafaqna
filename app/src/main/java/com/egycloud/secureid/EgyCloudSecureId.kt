package com.egycloud.secureid

import android.content.Context
import com.egycloud.secureid.agreement.AgreementApprovalEngine
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.audit.SecurityAuditManager
import com.egycloud.secureid.auth.AuthCore
import com.egycloud.secureid.data.FirestoreSecureIdStore
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.identity.IdentityVerificationManager
import com.egycloud.secureid.passkey.HttpPasskeyRpClient
import com.egycloud.secureid.passkey.PasskeyManager
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.privacy.PrivacyConsentManager
import com.egycloud.secureid.qr.QrChallengeEngine
import com.egycloud.secureid.recovery.AccountRecoveryManager
import com.egycloud.secureid.session.SessionSecurityManager
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Modular, reusable facade for **Egy Cloud Secure ID** (`com.egycloud.secureid`).
 * Designed so Etafaqna and future Egy Cloud Android applications can wire a single
 * cohesive security SDK without coupling UI code to cryptographic or Firestore internals.
 */
class EgyCloudSecureId(
    context: Context,
    firestore: FirebaseFirestore,
    rpBaseUrl: String = ""
) {
    val store: SecureIdStore = FirestoreSecureIdStore(firestore)
    val rpClient: PasskeyRpClient = HttpPasskeyRpClient(rpBaseUrl)
    val authCore: AuthCore = AuthCore
    val passkeyManager: PasskeyManager = PasskeyManager(context.applicationContext, store, rpClient)
    val recoveryManager: AccountRecoveryManager = AccountRecoveryManager()
    val qrChallengeEngine: QrChallengeEngine = QrChallengeEngine(
        store = store,
        rpBaseUrl = rpBaseUrl,
        rpClient = rpClient
    )
    val sessionSecurityManager: SessionSecurityManager = SessionSecurityManager(context.applicationContext, store)
    val identityVerificationManager: IdentityVerificationManager = IdentityVerificationManager()
    val agreementIntegrityEngine: AgreementIntegrityEngine = AgreementIntegrityEngine
    val agreementApprovalEngine: AgreementApprovalEngine = AgreementApprovalEngine(
        store = store,
        rpClient = rpClient
    )
    val securityAuditManager: SecurityAuditManager = SecurityAuditManager(store)
    val privacyConsentManager: PrivacyConsentManager = PrivacyConsentManager(context.applicationContext, store)
}
