package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.egycloud.secureid.EgyCloudSecureId
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.auth.AuthCore
import com.egycloud.secureid.data.RecoveryStateSnapshot
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.AuthenticityVerificationReport
import com.egycloud.secureid.model.CategoryStatusItem
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrConsumeValidationResult
import com.egycloud.secureid.model.RecoveryCodeState
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.model.VerificationTier
import com.egycloud.secureid.passkey.PasskeyAssertionOutcome
import com.egycloud.secureid.passkey.PasskeyEnrollmentOutcome
import com.egycloud.secureid.qr.QrBitmapCodec
import com.egycloud.secureid.session.ServerStrongAuthGrant
import com.egycloud.secureid.session.StrongAuthGrantBinding
import com.egycloud.secureid.recovery.LocalSecretVault
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.UserProfile
import com.example.util.CryptoAndPdfUtils
import com.example.util.DeepLinkSanitizer
import com.example.util.SanitizedDeepLink
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class SecurityCenterUiState(
    val uid: String = "",
    val email: String? = null,
    val userProfile: UserProfile? = null,
    val verificationTier: VerificationTier = VerificationTier.TIER_0_UNAUTHENTICATED,
    val categoryStatuses: List<CategoryStatusItem> = emptyList(),
    val passkeyMode: PasskeyMode = PasskeyMode.LOCAL_KEYSTORE_FALLBACK,
    val isRpConfigured: Boolean = false,
    val passkeys: List<PasskeyCredentialRecord> = emptyList(),
    val sessions: List<SecuritySession> = emptyList(),
    val currentSessionId: String = "",
    val currentSessionRevokedRemotely: Boolean = false,
    val totpEnabled: Boolean = false,
    val totpServerBacked: Boolean = false,
    val hasLocalTotpSecret: Boolean = false,
    val pendingTotpSecret: String? = null,
    val pendingTotpUri: String? = null,
    val pendingTotpQrBitmap: Bitmap? = null,
    val pendingTotpServerBacked: Boolean = false,
    val recoveryState: RecoveryCodeState = RecoveryCodeState(),
    val recoveryHoldUntilMs: Long? = null,
    val hasActiveStrongFactor: Boolean = false,
    val generatedRecoveryCodesSingleDisplay: List<String> = emptyList(),
    val auditEvents: List<SecurityAuditEvent> = emptyList(),
    val privacyConsent: PrivacyConsentState = PrivacyConsentState(),
    val activeQrChallenge: QrChallenge? = null,
    val activeQrUri: String? = null,
    val activeQrBitmap: Bitmap? = null,
    val qrScannerOpen: Boolean = false,
    val inspectedQrResult: QrConsumeValidationResult? = null,
    val authenticityDialogOpen: Boolean = false,
    val authenticityResult: AgreementAuthenticityProof? = null,
    val authenticityReport: AuthenticityVerificationReport? = null,
    val authenticityPresentedHash: String? = null,
    val authenticitySelectedDocName: String? = null,
    val authenticitySelectedDocSha256: String? = null,
    val authenticitySearchError: String? = null,
    val isBusy: Boolean = false,
    val snackbarMessage: String? = null
)

class SecurityCenterViewModel(
    private val currentUserId: String,
    private val secureIdSdk: EgyCloudSecureId,
    private val repository: ContractRepository,
    appContext: Context
) : ViewModel() {

    private val secretVault = LocalSecretVault(appContext.applicationContext, currentUserId)

    private val pendingTotpSecretFlow = MutableStateFlow<String?>(null)
    private val pendingTotpUriFlow = MutableStateFlow<String?>(null)
    private val pendingTotpQrFlow = MutableStateFlow<Bitmap?>(null)
    private val pendingTotpServerBackedFlow = MutableStateFlow(false)
    private val pendingTotpManageGrantIdFlow = MutableStateFlow<String?>(null)
    private val hasLocalTotpSecretFlow = MutableStateFlow(false)
    private val generatedRecoveryCodesFlow = MutableStateFlow<List<String>>(emptyList())
    private val privacyConsentFlow = MutableStateFlow(secureIdSdk.privacyConsentManager.loadLocalConsent())

    private val activeQrChallengeFlow = MutableStateFlow<QrChallenge?>(null)
    private val activeQrUriFlow = MutableStateFlow<String?>(null)
    private val activeQrBitmapFlow = MutableStateFlow<Bitmap?>(null)
    private val qrScannerOpenFlow = MutableStateFlow(false)
    private val inspectedQrResultFlow = MutableStateFlow<QrConsumeValidationResult?>(null)
    private val authenticityDialogOpenFlow = MutableStateFlow(false)
    private val authenticityResultFlow = MutableStateFlow<AgreementAuthenticityProof?>(null)
    private val authenticityReportFlow = MutableStateFlow<AuthenticityVerificationReport?>(null)
    private val authenticityPresentedHashFlow = MutableStateFlow<String?>(null)
    private val authenticitySelectedDocNameFlow = MutableStateFlow<String?>(null)
    private val authenticitySelectedDocSha256Flow = MutableStateFlow<String?>(null)
    private val authenticitySearchErrorFlow = MutableStateFlow<String?>(null)
    private val isBusyFlow = MutableStateFlow(false)
    private val snackbarMessageFlow = MutableStateFlow<String?>(null)

    private val profileFlow = repository.observeUserProfile(currentUserId)
        .catch { emit(null) }
    private val contractsFlow = repository.observeContracts(currentUserId)
        .catch { emit(emptyList()) }
    private val credentialsFlow = secureIdSdk.store.observeCredentials(currentUserId)
        .catch { emit(emptyList()) }
    private val sessionsFlow = secureIdSdk.store.observeSessions(currentUserId)
        .catch { emit(emptyList()) }
    private val recoveryDocFlow = secureIdSdk.store.observeRecoveryDocument(currentUserId)
        .catch { emit(RecoveryStateSnapshot()) }
    private val auditEventsFlow = secureIdSdk.securityAuditManager.observeEvents(currentUserId)
        .catch { emit(emptyList()) }

    private data class RemoteStreamsBundle(
        val profile: UserProfile?,
        val contracts: List<ContractRecord>,
        val credentials: List<PasskeyCredentialRecord>,
        val sessions: List<SecuritySession>,
        val recovery: RecoveryStateSnapshot
    )

    private data class TotpRecoveryUiBundle(
        val pendingSecret: String?,
        val pendingUri: String?,
        val pendingQr: Bitmap?,
        val pendingServerBacked: Boolean,
        val hasLocalSecret: Boolean,
        val generatedCodes: List<String>
    )

    private data class QrAndCheckBundle(
        val activeChallenge: QrChallenge?,
        val activeUri: String?,
        val activeBitmap: Bitmap?,
        val scannerOpen: Boolean,
        val inspected: QrConsumeValidationResult?
    )

    private data class AuthCheckBundle(
        val authDialogOpen: Boolean,
        val authProof: AgreementAuthenticityProof?,
        val authReport: AuthenticityVerificationReport?,
        val presentedHash: String?,
        val selectedDocName: String?,
        val selectedDocSha256: String?,
        val authError: String?
    )

    private val remoteStreamsFlow = combine(
        profileFlow,
        contractsFlow,
        credentialsFlow,
        sessionsFlow,
        recoveryDocFlow
    ) { profile, contracts, credentials, sessions, recovery ->
        RemoteStreamsBundle(profile, contracts, credentials, sessions, recovery)
    }

    private val totpPendingFlow = combine(
        pendingTotpSecretFlow,
        pendingTotpUriFlow,
        pendingTotpQrFlow,
        pendingTotpServerBackedFlow
    ) { s, u, q, sb -> listOf(s, u, q, sb) }

    private val totpRecoveryBundleFlow = combine(
        totpPendingFlow,
        hasLocalTotpSecretFlow,
        generatedRecoveryCodesFlow
    ) { pending, h, c ->
        TotpRecoveryUiBundle(
            pendingSecret = pending[0] as String?,
            pendingUri = pending[1] as String?,
            pendingQr = pending[2] as Bitmap?,
            pendingServerBacked = pending[3] as Boolean,
            hasLocalSecret = h,
            generatedCodes = c
        )
    }

    private val qrBundleFlow = combine(
        activeQrChallengeFlow,
        activeQrUriFlow,
        activeQrBitmapFlow,
        qrScannerOpenFlow,
        inspectedQrResultFlow
    ) { ch, uri, bmp, open, inspected ->
        QrAndCheckBundle(ch, uri, bmp, open, inspected)
    }

    private val authDocDetailsFlow = combine(
        authenticityPresentedHashFlow,
        authenticitySelectedDocNameFlow,
        authenticitySelectedDocSha256Flow,
        authenticitySearchErrorFlow
    ) { ph, dn, dh, err -> listOf(ph, dn, dh, err) }

    private val authCheckBundleFlow = combine(
        authenticityDialogOpenFlow,
        authenticityResultFlow,
        authenticityReportFlow,
        authDocDetailsFlow
    ) { open, proof, report, doc ->
        AuthCheckBundle(
            authDialogOpen = open,
            authProof = proof,
            authReport = report,
            presentedHash = doc[0],
            selectedDocName = doc[1],
            selectedDocSha256 = doc[2],
            authError = doc[3]
        )
    }

    private val uiInteractionTripleFlow = combine(
        totpRecoveryBundleFlow,
        qrBundleFlow,
        authCheckBundleFlow,
        isBusyFlow,
        snackbarMessageFlow
    ) { totp, qr, authCheck, busy, msg ->
        listOf(totp, qr, authCheck, busy, msg)
    }

    val uiState: StateFlow<SecurityCenterUiState> = combine(
        remoteStreamsFlow,
        auditEventsFlow,
        privacyConsentFlow,
        uiInteractionTripleFlow
    ) { remote, auditEvents, consent, uiList ->
        val totpBundle = uiList[0] as TotpRecoveryUiBundle
        val qrBundle = uiList[1] as QrAndCheckBundle
        val authCheck = uiList[2] as AuthCheckBundle
        val busy = uiList[3] as Boolean
        val snackbar = uiList[4] as String?

        val profile = remote.profile
        val contracts = remote.contracts
        val recoverySnap = remote.recovery
        // A missing profile means its server-owned epoch is unknown: fail
        // closed until the profile has loaded instead of showing stale keys.
        val effectiveCredentials = remote.credentials.map {
            it.effectiveForSecurityEpoch(profile?.securityEpoch)
        }
        val currentSessionId = secureIdSdk.sessionSecurityManager.currentSessionId

        val participationCount = contracts.count { it.memberUids.contains(currentUserId) }
        val signatureCount = contracts.count {
            it.memberUids.contains(currentUserId) &&
                (it.signatureCount > 0L ||
                    it.status == com.example.data.ContractStatus.SIGNED.name ||
                    it.status == com.example.data.ContractStatus.COMPLETED.name)
        }
        val activeApprovalCount = contracts.count {
            it.memberUids.contains(currentUserId) &&
                (it.status == com.example.data.ContractStatus.SIGNED.name ||
                    it.status == com.example.data.ContractStatus.COMPLETED.name)
        }

        val email = Firebase.auth.currentUser?.email ?: profile?.email
        val totpConfig = TotpConfig(
            enabled = recoverySnap.totpEnabled,
            issuer = recoverySnap.totpIssuer,
            accountLabel = recoverySnap.totpAccountLabel,
            secretFingerprint = recoverySnap.totpSecretFingerprint,
            configuredAtMs = recoverySnap.totpConfiguredAtMs,
            isServerBacked = recoverySnap.totpServerBacked
        )
        val authInput = AuthCore.AuthEvaluationInput(
            firebaseUid = currentUserId,
            email = email,
            passkeys = effectiveCredentials,
            totpConfig = totpConfig,
            legacyVerifiedPhone = profile?.effectiveVerifiedPhone,
            isLegacyPhoneVerified = profile?.hasVerifiedPhone == true,
            identityStatus = profile?.identityReviewStatusEnum
                ?: com.egycloud.secureid.model.IdentityReviewStatus.UNVERIFIED,
            agreementParticipationCount = participationCount,
            activeAgreementApprovalCount = activeApprovalCount,
            signatureCount = signatureCount
        )

        val currentSessionRecord = remote.sessions.firstOrNull { it.sessionId == currentSessionId }
        val revokedRemotely = currentSessionRecord != null && !currentSessionRecord.active

        val decoratedSessions = remote.sessions.map { sess ->
            sess.copy(isCurrentDevice = sess.sessionId == currentSessionId)
        }

        val recoveryState = secureIdSdk.recoveryManager.evaluateState(
            entries = recoverySnap.codeHashes,
            lastGeneratedAtMs = recoverySnap.lastGeneratedAtMs
        )

        val isRpConfigured = secureIdSdk.passkeyManager.isRpConfigured()
        val hasActiveStrongFactor = isRpConfigured && (
            effectiveCredentials.any { it.active && it.mode == PasskeyMode.FIDO2_RP_CONFIGURED.wireValue } ||
                (recoverySnap.totpEnabled && recoverySnap.totpServerBacked)
            )

        SecurityCenterUiState(
            uid = currentUserId,
            email = email,
            userProfile = profile,
            verificationTier = AuthCore.computeTier(authInput),
            categoryStatuses = AuthCore.evaluateVerificationCategories(authInput),
            passkeyMode = secureIdSdk.passkeyManager.currentPasskeyMode(),
            isRpConfigured = isRpConfigured,
            passkeys = effectiveCredentials,
            sessions = decoratedSessions,
            currentSessionId = currentSessionId,
            currentSessionRevokedRemotely = revokedRemotely,
            totpEnabled = recoverySnap.totpEnabled,
            totpServerBacked = recoverySnap.totpServerBacked,
            hasLocalTotpSecret = totpBundle.hasLocalSecret,
            pendingTotpSecret = totpBundle.pendingSecret,
            pendingTotpUri = totpBundle.pendingUri,
            pendingTotpQrBitmap = totpBundle.pendingQr,
            pendingTotpServerBacked = totpBundle.pendingServerBacked,
            recoveryState = recoveryState,
            recoveryHoldUntilMs = profile?.recoveryHoldUntilMs,
            hasActiveStrongFactor = hasActiveStrongFactor,
            generatedRecoveryCodesSingleDisplay = totpBundle.generatedCodes,
            auditEvents = auditEvents,
            privacyConsent = consent,
            activeQrChallenge = qrBundle.activeChallenge,
            activeQrUri = qrBundle.activeUri,
            activeQrBitmap = qrBundle.activeBitmap,
            qrScannerOpen = qrBundle.scannerOpen,
            inspectedQrResult = qrBundle.inspected,
            authenticityDialogOpen = authCheck.authDialogOpen,
            authenticityResult = authCheck.authProof,
            authenticityReport = authCheck.authReport,
            authenticityPresentedHash = authCheck.presentedHash,
            authenticitySelectedDocName = authCheck.selectedDocName,
            authenticitySelectedDocSha256 = authCheck.selectedDocSha256,
            authenticitySearchError = authCheck.authError,
            isBusy = busy,
            snackbarMessage = snackbar
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SecurityCenterUiState(uid = currentUserId))

    init {
        viewModelScope.launch {
            runCatching {
                secureIdSdk.sessionSecurityManager.registerOrHeartbeatCurrentSession(currentUserId)
            }
            // Local TOTP secrets are no longer used for authentication or recovery fallback.
            hasLocalTotpSecretFlow.value = false
        }
    }

    fun hasFreshAuth(): Boolean = secureIdSdk.sessionSecurityManager.isFreshlyAuthenticated()

    fun markFreshAuthCompleted() {
        secureIdSdk.sessionSecurityManager.markFreshAuthenticationCompleted()
    }

    fun enrollPasskey(
        activityContext: Context,
        label: String,
        strongAuthGrantId: String? = null
    ) {
        isBusyFlow.value = true
        viewModelScope.launch {
            val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "CREDENTIAL_MANAGE",
                    expectedTargetId = "passkey_enroll",
                    allowRecoveryCode = false
                )?.grantId
            val outcome = secureIdSdk.passkeyManager.enrollPasskey(
                activityContext = activityContext,
                uid = currentUserId,
                label = label,
                strongAuthGrantId = effectiveGrantId,
                sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
            )
            when (outcome) {
                is PasskeyEnrollmentOutcome.Enrolled -> {
                    val modeText = if (outcome.record.mode == PasskeyMode.FIDO2_RP_CONFIGURED.wireValue) {
                        "FIDO2 Passkey"
                    } else {
                        "مفتاح Keystore EC P-256"
                    }
                    runCatching {
                        secureIdSdk.securityAuditManager.logEvent(
                            uid = currentUserId,
                            eventType = "PASSKEY_ENROLLED",
                            category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                            titleAr = "تم تسجيل $modeText جديد",
                            detailAr = "التسمية: ${outcome.record.label}",
                            severity = "INFO"
                        )
                    }
                    snackbarMessageFlow.value = "تم تسجيل مفتاح الجهاز بنجاح (${outcome.record.label}) ✓"
                }
                is PasskeyEnrollmentOutcome.Failed -> {
                    snackbarMessageFlow.value = outcome.messageAr
                }
            }
            isBusyFlow.value = false
        }
    }

    fun renamePasskey(credentialId: String, newLabel: String) {
        if (newLabel.isBlank()) return
        viewModelScope.launch {
            runCatching {
                secureIdSdk.passkeyManager.renameCredential(currentUserId, credentialId, newLabel)
            }.onSuccess {
                snackbarMessageFlow.value = "تمت إعادة تسمية مفتاح المرور ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر تعديل التسمية."
            }
        }
    }

    fun revokePasskey(
        credentialId: String,
        strongAuthGrantId: String? = null
    ) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                        expectedAction = "CREDENTIAL_MANAGE",
                        expectedTargetId = credentialId,
                        allowRecoveryCode = false
                    )?.grantId
                secureIdSdk.passkeyManager.revokeCredential(
                    uid = currentUserId,
                    credentialId = credentialId,
                    strongAuthGrantId = effectiveGrantId,
                    sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
                )
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "PASSKEY_REVOKED",
                    category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                    titleAr = "تم إلغاء مفتاح مرور / جهاز",
                    detailAr = "المعرف: $credentialId",
                    severity = "ALERT"
                )
            }.onSuccess {
                snackbarMessageFlow.value = "تم إلغاء المفتاح وحذفه من سجل الاستخدام ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر إلغاء المفتاح."
            }
            isBusyFlow.value = false
        }
    }

    fun beginTotpSetup(
        accountLabel: String? = null,
        strongAuthGrantId: String? = null
    ) {
        isBusyFlow.value = true
        viewModelScope.launch {
            if (!secureIdSdk.rpClient.isConfigured) {
                snackbarMessageFlow.value = "يتطلب إعداد المصادقة الثنائية TOTP الاتصال بخادم Egy Cloud Secure ID الموثق."
                isBusyFlow.value = false
                return@launch
            }
            val token = runCatching {
                Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
            if (token.isNullOrBlank()) {
                snackbarMessageFlow.value = "يلزم تسجيل الدخول بحساب Google لإعداد TOTP على الخادم."
                isBusyFlow.value = false
                return@launch
            }
            val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "CREDENTIAL_MANAGE",
                    expectedTargetId = "totp_setup",
                    allowRecoveryCode = false
                )?.grantId
            val res = secureIdSdk.rpClient.setupTotp(
                firebaseIdToken = token,
                strongAuthGrantId = effectiveGrantId,
                sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
            )
            res.onSuccess { setup ->
                val bmp = withContext(Dispatchers.Default) {
                    QrBitmapCodec.encodeToBitmap(setup.otpauthUri, sizePx = 480)
                }
                pendingTotpManageGrantIdFlow.value = effectiveGrantId
                pendingTotpSecretFlow.value = setup.manualSecret
                pendingTotpUriFlow.value = setup.otpauthUri
                pendingTotpQrFlow.value = bmp
                pendingTotpServerBackedFlow.value = true
            }.onFailure { err ->
                pendingTotpManageGrantIdFlow.value = null
                snackbarMessageFlow.value = "تعذر بدء إعداد TOTP على الخادم: ${err.message}"
            }
            isBusyFlow.value = false
        }
    }

    fun cancelTotpSetup() {
        pendingTotpManageGrantIdFlow.value = null
        pendingTotpSecretFlow.value = null
        pendingTotpUriFlow.value = null
        pendingTotpQrFlow.value = null
        pendingTotpServerBackedFlow.value = false
    }

    fun confirmTotpSetup(
        candidateCode: String,
        strongAuthGrantId: String? = null
    ) {
        val secret = pendingTotpSecretFlow.value ?: return
        isBusyFlow.value = true
        viewModelScope.launch {
            if (!pendingTotpServerBackedFlow.value || !secureIdSdk.rpClient.isConfigured) {
                snackbarMessageFlow.value = "يتطلب تفعيل TOTP الاتصال بخادم Egy Cloud Secure ID الموثق."
                isBusyFlow.value = false
                return@launch
            }
            val token = runCatching {
                Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull()
            if (token.isNullOrBlank()) {
                snackbarMessageFlow.value = "انتهت جلسة Google — أعد تسجيل الدخول."
                isBusyFlow.value = false
                return@launch
            }
            val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: pendingTotpManageGrantIdFlow.value
                ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "CREDENTIAL_MANAGE",
                    expectedTargetId = "totp_setup",
                    allowRecoveryCode = false
                )?.grantId
            val confirmRes = secureIdSdk.rpClient.confirmTotp(
                firebaseIdToken = token,
                code = candidateCode,
                strongAuthGrantId = effectiveGrantId,
                sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
            )
            confirmRes.onSuccess {
                val label = uiState.value.email ?: currentUserId.take(10)
                val fingerprint = secureIdSdk.recoveryManager.sha256Hex(secret).take(24)
                runCatching {
                    withContext(Dispatchers.IO) { secretVault.clearSecret() }
                    hasLocalTotpSecretFlow.value = false
                    secureIdSdk.securityAuditManager.logEvent(
                        uid = currentUserId,
                        eventType = "TOTP_ENABLED_SERVER",
                        category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                        titleAr = "تفعيل TOTP المشفر على الخادم (AES-256-GCM)",
                        detailAr = "تم حفظ المفتاح ومرآة الحالة من الخادم (بصمة: ${fingerprint.take(8)}، الحساب: $label)",
                        severity = "INFO"
                    )
                }
                cancelTotpSetup()
                snackbarMessageFlow.value = "تم تفعيل TOTP المشفر على الخادم بنجاح ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = "فشل تأكيد TOTP على الخادم: ${err.message}"
            }
            isBusyFlow.value = false
        }
    }

    private fun enrichBinding(binding: StrongAuthGrantBinding?): StrongAuthGrantBinding? =
        binding?.copy(
            sessionId = binding.sessionId?.takeIf { it.isNotBlank() }
                ?: secureIdSdk.sessionSecurityManager.currentSessionId
        )

    suspend fun verifyStrongAuthWithPasskey(
        activityContext: Context,
        binding: StrongAuthGrantBinding? = null
    ): Result<ServerStrongAuthGrant> = runCatching {
        check(secureIdSdk.rpClient.isConfigured) {
            "خادم Egy Cloud Secure ID غير مهيأ (SECURE_ID_RP_BASE_URL)."
        }
        val effectiveBinding = enrichBinding(binding)
        when (val outcome = secureIdSdk.passkeyManager.authenticateWithFido2Rp(activityContext, effectiveBinding)) {
            is PasskeyAssertionOutcome.Verified -> {
                val grantId = outcome.strongAuthGrantId?.takeIf { it.isNotBlank() }
                    ?: error("لم يُرجع الخادم تصريح مصادقة قوي (strongAuthGrantId).")
                val grant = ServerStrongAuthGrant(
                    grantId = grantId,
                    authMethod = "WEBAUTHN_PASSKEY",
                    expiresAtMs = outcome.grantExpiresAtMs ?: (System.currentTimeMillis() + 300_000L),
                    credentialId = outcome.credentialId,
                    boundAction = effectiveBinding?.action,
                    boundTargetId = effectiveBinding?.targetId,
                    boundContractVersion = effectiveBinding?.contractVersion,
                    boundSnapshotHash = effectiveBinding?.snapshotHash,
                    boundSessionId = effectiveBinding?.sessionId,
                    boundChallengeHash = effectiveBinding?.challengeHash
                )
                secureIdSdk.sessionSecurityManager.recordServerStrongAuthGrant(grant)
                grant
            }
            is PasskeyAssertionOutcome.Failed -> error(outcome.messageAr)
        }
    }

    suspend fun verifyStrongAuthWithTotp(
        candidateCode: String,
        binding: StrongAuthGrantBinding? = null
    ): Result<ServerStrongAuthGrant> = runCatching {
        check(secureIdSdk.rpClient.isConfigured) {
            "خادم Egy Cloud Secure ID غير مهيأ (SECURE_ID_RP_BASE_URL)."
        }
        val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            ?: error("يلزم تسجيل الدخول بحساب Google أولاً.")
        val effectiveBinding = enrichBinding(binding)
        val res = secureIdSdk.rpClient.verifyTotpWithGrant(token, candidateCode, effectiveBinding).getOrThrow()
        val grant = ServerStrongAuthGrant(
            grantId = res.strongAuthGrantId,
            authMethod = res.authMethod,
            expiresAtMs = res.expiresAtMs,
            boundAction = effectiveBinding?.action,
            boundTargetId = effectiveBinding?.targetId,
            boundContractVersion = effectiveBinding?.contractVersion,
            boundSnapshotHash = effectiveBinding?.snapshotHash,
            boundSessionId = effectiveBinding?.sessionId,
            boundChallengeHash = effectiveBinding?.challengeHash
        )
        secureIdSdk.sessionSecurityManager.recordServerStrongAuthGrant(grant)
        grant
    }

    suspend fun verifyStrongAuthWithRecovery(
        candidateCode: String,
        binding: StrongAuthGrantBinding? = null
    ): Result<ServerStrongAuthGrant> = runCatching {
        check(secureIdSdk.rpClient.isConfigured) {
            "خادم Egy Cloud Secure ID غير مهيأ (SECURE_ID_RP_BASE_URL)."
        }
        val effectiveBinding = enrichBinding(binding)
        check(
            effectiveBinding?.action != "CONTRACT_APPROVE" &&
                effectiveBinding?.action != "CONTRACT_SIGN" &&
                effectiveBinding?.action != "QR_CONSUME" &&
                effectiveBinding?.action != "CREDENTIAL_MANAGE"
        ) {
            "لا يُسمح باستخدام رمز الاسترداد للاعتماد أو التوقيع أو تحديات QR أو إدارة عوامل الأمان."
        }
        val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            ?: error("يلزم تسجيل الدخول بحساب Google أولاً.")
        val res = secureIdSdk.rpClient.consumeRecoveryCodeWithGrant(token, candidateCode, effectiveBinding).getOrThrow()
        val grant = ServerStrongAuthGrant(
            grantId = res.strongAuthGrantId,
            authMethod = res.authMethod,
            expiresAtMs = res.expiresAtMs,
            boundAction = effectiveBinding?.action,
            boundTargetId = effectiveBinding?.targetId,
            boundContractVersion = effectiveBinding?.contractVersion,
            boundSnapshotHash = effectiveBinding?.snapshotHash,
            boundSessionId = effectiveBinding?.sessionId,
            boundChallengeHash = effectiveBinding?.challengeHash
        )
        secureIdSdk.sessionSecurityManager.recordServerStrongAuthGrant(grant)
        grant
    }

    fun verifyCurrentTotp(candidateCode: String) {
        isBusyFlow.value = true
        viewModelScope.launch {
            if (!uiState.value.totpServerBacked || !secureIdSdk.rpClient.isConfigured) {
                snackbarMessageFlow.value = "يتطلب التحقق من TOTP تفعيل المصادقة الخادمية والاتصال بخادم Egy Cloud Secure ID."
                isBusyFlow.value = false
                return@launch
            }
            verifyStrongAuthWithTotp(candidateCode).onSuccess {
                snackbarMessageFlow.value = "تم التحقق من رمز TOTP عبر الخادم ومنح تصريح مصادقة قوي ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = "رفض الخادم رمز TOTP: ${err.message}"
            }
            isBusyFlow.value = false
        }
    }

    fun disableTotp(
        verificationCode: String = "",
        strongAuthGrantId: String? = null
    ) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                check(uiState.value.totpServerBacked && secureIdSdk.rpClient.isConfigured) {
                    "يتطلب تعطيل TOTP اتصالاً بخادم Egy Cloud Secure ID الموثق."
                }
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: error("يلزم تسجيل الدخول أولاً.")
                val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                        expectedAction = "CREDENTIAL_MANAGE",
                        expectedTargetId = "totp_disable",
                        allowRecoveryCode = false
                    )?.grantId
                secureIdSdk.rpClient.disableTotp(
                    firebaseIdToken = token,
                    code = verificationCode,
                    strongAuthGrantId = effectiveGrantId,
                    sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
                ).getOrThrow()
                withContext(Dispatchers.IO) { secretVault.clearSecret() }
                hasLocalTotpSecretFlow.value = false
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "TOTP_DISABLED",
                    category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                    titleAr = "تعطيل المصادقة الثنائية TOTP",
                    detailAr = "تم إيقاف التحقق عبر تطبيق المصادقة على الخادم",
                    severity = "ALERT"
                )
            }.onSuccess {
                snackbarMessageFlow.value = "تم تعطيل المصادقة الثنائية TOTP."
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر تعطيل TOTP — أدخل رمز TOTP أو تحقق بمفتاح المرور."
            }
            isBusyFlow.value = false
        }
    }

    fun generateRecoveryCodes(strongAuthGrantId: String? = null) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                check(secureIdSdk.rpClient.isConfigured) {
                    "يتطلب توليد رموز الاسترداد الاتصال بخادم Egy Cloud Secure ID الموثق."
                }
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: error("يلزم تسجيل الدخول أولاً.")
                val effectiveGrantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                        expectedAction = "CREDENTIAL_MANAGE",
                        expectedTargetId = "recovery_generate",
                        allowRecoveryCode = false
                    )?.grantId
                val serverCodes = secureIdSdk.rpClient.generateRecoveryCodes(
                    firebaseIdToken = token,
                    strongAuthGrantId = effectiveGrantId,
                    sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
                ).getOrThrow()
                generatedRecoveryCodesFlow.value = serverCodes
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "RECOVERY_CODES_ROTATED",
                    category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                    titleAr = "توليد رموز استرداد جديدة",
                    detailAr = "تم إنشاء 8 رموز أحادية الاستخدام على الخادم وحفظ بصماتها المملحة",
                    severity = "ALERT"
                )
            }.onSuccess {
                snackbarMessageFlow.value = "تم توليد 8 رموز استرداد — احفظها الآن، لن تُعرض مجددًا."
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر توليد رموز الاسترداد."
            }
            isBusyFlow.value = false
        }
    }

    fun resetFactorsWithTwoRecoveryCodes(
        primaryCode: String,
        secondaryCode: String
    ) {
        val cleanPrimary = primaryCode.trim()
        val cleanSecondary = secondaryCode.trim()
        if (cleanPrimary.isBlank() || cleanSecondary.isBlank()) {
            snackbarMessageFlow.value = "أدخل رمزي استرداد مختلفين لإعادة تعيين عوامل الأمان."
            return
        }
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                check(secureIdSdk.rpClient.isConfigured) {
                    "يتطلب إعادة التعيين الآمن لعوامل الأمان الاتصال بخادم Egy Cloud Secure ID."
                }
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: error("يلزم تسجيل الدخول بحساب Google أولاً.")
                val result = secureIdSdk.rpClient.resetFactorsWithRecovery(
                    firebaseIdToken = token,
                    primaryCode = cleanPrimary,
                    secondaryCode = cleanSecondary
                ).getOrThrow()
                withContext(Dispatchers.IO) { secretVault.clearSecret() }
                hasLocalTotpSecretFlow.value = false
                secureIdSdk.sessionSecurityManager.clearServerStrongAuthGrant()
                cancelTotpSetup()
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "RECOVERY_FACTOR_RESET",
                    category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                    titleAr = "إعادة تعيين عوامل الأمان برمزي استرداد (تجميد 24 ساعة)",
                    detailAr = "تم إلغاء ${result.revokedCredentialCount} مفتاح مرور وإيقاف TOTP وتفعيل تجميد التوقيع 24 ساعة.",
                    severity = "CRITICAL"
                )
                result
            }.onSuccess { result ->
                snackbarMessageFlow.value =
                    "تمت إعادة التعيين وتجميد التوقيع والموافقات لمدة 24 ساعة ✓ (متبقي ${result.remainingRecoveryCount} رمز)."
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر إعادة تعيين عوامل الأمان."
            }
            isBusyFlow.value = false
        }
    }

    fun dismissRecoveryCodesDisplay() {
        generatedRecoveryCodesFlow.value = emptyList()
    }

    fun consumeRecoveryCode(candidate: String) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                check(secureIdSdk.rpClient.isConfigured) {
                    "يتطلب التحقق من رمز الاسترداد الاتصال بخادم Egy Cloud Secure ID الموثق."
                }
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: error("يلزم تسجيل الدخول أولاً.")
                val grantRes = secureIdSdk.rpClient.consumeRecoveryCodeWithGrant(token, candidate).getOrThrow()
                val remaining = grantRes.remainingCount ?: 0
                secureIdSdk.sessionSecurityManager.recordServerStrongAuthGrant(
                    ServerStrongAuthGrant(
                        grantId = grantRes.strongAuthGrantId,
                        authMethod = grantRes.authMethod,
                        expiresAtMs = grantRes.expiresAtMs
                    )
                )
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "RECOVERY_CODE_USED_SERVER",
                    category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                    titleAr = "استخدام رمز استرداد أحادي على الخادم",
                    detailAr = "المتبقي: $remaining رموز",
                    severity = "ALERT"
                )
                snackbarMessageFlow.value = "تم التحقق من رمز الاسترداد واستهلاكه على الخادم (متبقي $remaining) ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر التحقق من رمز الاسترداد."
            }
            isBusyFlow.value = false
        }
    }

    fun createQrChallenge(
        purpose: QrChallengePurpose,
        targetContractId: String? = null,
        targetSessionId: String? = null,
        targetInviteCode: String? = null,
        agreementSnapshotHash: String? = null,
        agreementVersion: Long? = null,
        authenticityRefCode: String? = null
    ) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                val issuerName = uiState.value.userProfile?.displayName?.takeIf { it.isNotBlank() }
                    ?: Firebase.auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
                    ?: "مستخدم اتفقنا"
                val challenge = secureIdSdk.qrChallengeEngine.createAndPersistChallenge(
                    purpose = purpose,
                    issuerUid = currentUserId,
                    issuerDisplayName = issuerName,
                    targetContractId = targetContractId,
                    targetSessionId = targetSessionId,
                    targetInviteCode = targetInviteCode,
                    agreementSnapshotHash = agreementSnapshotHash,
                    agreementVersion = agreementVersion,
                    authenticityRefCode = authenticityRefCode
                )
                val uri = secureIdSdk.qrChallengeEngine.buildChallengePayloadUri(
                    purpose = purpose,
                    token = challenge.tokenForCreatorQrOnly,
                    authenticityRefCode = challenge.authenticityRefCode
                )
                val bmp = withContext(Dispatchers.Default) {
                    QrBitmapCodec.encodeToBitmap(uri, sizePx = 560)
                }
                activeQrChallengeFlow.value = challenge
                activeQrUriFlow.value = uri
                activeQrBitmapFlow.value = bmp
                secureIdSdk.securityAuditManager.logEvent(
                    uid = currentUserId,
                    eventType = "QR_CHALLENGE_CREATED",
                    category = purpose.wireValue,
                    titleAr = "إنشاء تحدي QR: ${purpose.labelAr}",
                    detailAr = "مرجع التحدي: ${challenge.challengeHash.take(10)}",
                    severity = "INFO"
                )
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر إنشاء رمز QR الآمن."
            }
            isBusyFlow.value = false
        }
    }

    fun revokeActiveQrChallenge() {
        val current = activeQrChallengeFlow.value ?: return
        viewModelScope.launch {
            runCatching {
                secureIdSdk.qrChallengeEngine.revokeChallenge(current.challengeHash)
            }
            dismissActiveQrChallenge()
            snackbarMessageFlow.value = "تم إلغاء صلاحية رمز QR ✓"
        }
    }

    fun dismissActiveQrChallenge() {
        activeQrChallengeFlow.value = null
        activeQrUriFlow.value = null
        activeQrBitmapFlow.value = null
    }

    fun openQrScanner() {
        qrScannerOpenFlow.value = true
    }

    fun dismissQrScanner() {
        qrScannerOpenFlow.value = false
    }

    fun inspectQrRaw(rawText: String) {
        qrScannerOpenFlow.value = false
        val trimmed = rawText.trim()
        val sanitized = DeepLinkSanitizer.parseFromString(trimmed)
        if (sanitized is SanitizedDeepLink.VerifyAuthenticity) {
            openAuthenticityChecker(sanitized.refCode, sanitized.presentedHash)
            return
        }
        if (trimmed.startsWith("EC-", ignoreCase = true) && !trimmed.contains("://")) {
            openAuthenticityChecker(trimmed)
            return
        }
        isBusyFlow.value = true
        viewModelScope.launch {
            val result = runCatching {
                secureIdSdk.qrChallengeEngine.inspectScannedQr(trimmed)
            }.getOrElse { err ->
                QrConsumeValidationResult.Invalid(
                    "INSPECT_ERROR",
                    err.localizedMessage ?: "تعذر فحص رمز QR."
                )
            }
            isBusyFlow.value = false
            when (result) {
                is QrConsumeValidationResult.Valid -> {
                    if (result.challenge.purposeEnum == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                        val ref = result.payload.authenticityRefCode ?: result.challenge.authenticityRefCode
                        if (!ref.isNullOrBlank()) {
                            openAuthenticityChecker(ref)
                        } else {
                            snackbarMessageFlow.value = "رمز التحقق لا يحتوي على مرجع الاتفاق."
                        }
                    } else {
                        inspectedQrResultFlow.value = result
                    }
                }
                is QrConsumeValidationResult.Invalid -> {
                    snackbarMessageFlow.value = result.reasonAr
                }
            }
        }
    }

    fun clearInspectedQr() {
        inspectedQrResultFlow.value = null
    }

    fun hasValidServerStrongAuthGrant(): Boolean =
        secureIdSdk.sessionSecurityManager.peekValidServerStrongAuthGrant() != null

    fun consumeInspectedQrChallenge(
        strongAuthGrantId: String? = null,
        onJoinContract: (contractId: String) -> Unit = {},
        onOpenContract: (contractId: String) -> Unit = {}
    ) {
        val valid = inspectedQrResultFlow.value as? QrConsumeValidationResult.Valid ?: return
        val purpose = valid.payload.purpose
        val allowRecoveryForQr = false
        val effectiveGrantId = if (purpose.requiresFreshAuthToConsume) {
            strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "QR_CONSUME",
                    expectedTargetId = valid.payload.challengeHash,
                    expectedChallengeHash = valid.payload.challengeHash,
                    allowRecoveryCode = allowRecoveryForQr
                )?.grantId
                ?: run {
                    snackbarMessageFlow.value = "يتطلب هذا الإجراء الحساس مصادقة قوية من الخادم (Passkey أو TOTP)."
                    return
                }
        } else {
            null
        }
        isBusyFlow.value = true
        viewModelScope.launch {
            val consumedResult = secureIdSdk.qrChallengeEngine.consumeChallenge(
                payload = valid.payload,
                consumerUid = currentUserId,
                expectedPurpose = purpose,
                strongAuthGrantId = effectiveGrantId,
                sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
            )
            consumedResult.onSuccess { consumed ->
                inspectedQrResultFlow.value = null
                when (purpose) {
                    QrChallengePurpose.AGREEMENT_INVITATION,
                    QrChallengePurpose.AGREEMENT_PARTICIPATION -> {
                        val code = consumed.targetInviteCode
                        val contractId = consumed.targetContractId
                        if (!code.isNullOrBlank()) {
                            val joinRes = repository.joinContractByInviteCode(code)
                            if (joinRes.isSuccess) {
                                val joinedId = joinRes.getOrNull() ?: contractId
                                snackbarMessageFlow.value = "تم الانضمام للاتفاق عبر رمز QR بنجاح ✓"
                                if (!joinedId.isNullOrBlank()) onJoinContract(joinedId)
                            } else {
                                snackbarMessageFlow.value =
                                    joinRes.exceptionOrNull()?.localizedMessage ?: "تم التحقق من التحدي ولكن تعذر الانضمام."
                            }
                        } else if (!contractId.isNullOrBlank()) {
                            snackbarMessageFlow.value = "تم تأكيد المشاركة في الاتفاق عبر QR ✓"
                            onOpenContract(contractId)
                        }
                    }
                    QrChallengePurpose.CROSS_DEVICE_SESSION_AUTH -> {
                        secureIdSdk.sessionSecurityManager.authorizeCrossDeviceSessionFromQr(
                            uid = currentUserId,
                            challenge = consumed
                        )
                        snackbarMessageFlow.value = "تم تفويض جلسة الجهاز الآخر عبر QR بنجاح ✓"
                    }
                    QrChallengePurpose.ACCOUNT_LINKING -> {
                        secureIdSdk.securityAuditManager.logEvent(
                            uid = currentUserId,
                            eventType = "ACCOUNT_DEVICE_LINKED_QR",
                            category = "DEVICE_CREDENTIAL_AUTHENTICATION",
                            titleAr = "ربط جهاز / اعتماد عبر QR",
                            detailAr = "تم تأكيد ربط الطلب الصادر عن ${consumed.issuerDisplayName}",
                            severity = "ALERT"
                        )
                        snackbarMessageFlow.value = "تم تأكيد ربط الجهاز بنجاح ✓"
                    }
                    QrChallengePurpose.IN_PERSON_CONFIRMATION -> {
                        val contractId = consumed.targetContractId
                        if (!contractId.isNullOrBlank()) {
                            secureIdSdk.securityAuditManager.logEvent(
                                uid = currentUserId,
                                eventType = "IN_PERSON_QR_CONFIRMED",
                                category = "AGREEMENT_APPROVAL",
                                titleAr = "تأكيد تقابل الأطراف حضوريًا",
                                detailAr = "اتفاق: ${contractId.take(10)} مع ${consumed.issuerDisplayName}",
                                severity = "INFO"
                            )
                            snackbarMessageFlow.value = "تم تأكيد الحضور والمقابلة الشخصية للأطراف ✓ — أكمل اعتماد النسخة من شاشة العقد."
                            onOpenContract(contractId)
                        } else {
                            snackbarMessageFlow.value = "تم تأكيد المقابلة الحضورية ✓"
                        }
                    }
                    QrChallengePurpose.AGREEMENT_APPROVAL -> {
                        val contractId = consumed.targetContractId
                        if (!contractId.isNullOrBlank()) {
                            snackbarMessageFlow.value = "تم استهلاك رمز QR بنجاح ✓ — أكمل اعتماد العقد الصريح من شاشة العقد."
                            onOpenContract(contractId)
                        }
                    }
                    QrChallengePurpose.AGREEMENT_AUTHENTICITY -> {
                        val ref = consumed.authenticityRefCode
                        if (!ref.isNullOrBlank()) openAuthenticityChecker(ref)
                    }
                }
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر تنفيذ تحدي QR — ربما انتهى أو استُخدم مسبقًا."
            }
            isBusyFlow.value = false
        }
    }

    private fun contractsFlowValueFor(contractId: String): ContractRecord? =
        latestContractsList.firstOrNull { it.id == contractId }

    private var latestContractsList: List<ContractRecord> = emptyList()

    init {
        viewModelScope.launch {
            contractsFlow.collect { latestContractsList = it }
        }
    }

    fun openAuthenticityChecker(initialRef: String? = null, initialPresentedHash: String? = null) {
        authenticityDialogOpenFlow.value = true
        authenticityResultFlow.value = null
        authenticityReportFlow.value = null
        authenticityPresentedHashFlow.value = initialPresentedHash
        authenticitySelectedDocNameFlow.value = null
        authenticitySelectedDocSha256Flow.value = null
        authenticitySearchErrorFlow.value = null
        if (!initialRef.isNullOrBlank()) {
            lookupAuthenticity(initialRef)
        }
    }

    fun dismissAuthenticityChecker() {
        authenticityDialogOpenFlow.value = false
        authenticityResultFlow.value = null
        authenticityReportFlow.value = null
        authenticityPresentedHashFlow.value = null
        authenticitySelectedDocNameFlow.value = null
        authenticitySelectedDocSha256Flow.value = null
        authenticitySearchErrorFlow.value = null
    }

    fun selectAuthenticityDocument(context: Context, uri: Uri, currentRefInput: String = "") {
        isBusyFlow.value = true
        viewModelScope.launch {
            val (name, sha) = withContext(Dispatchers.IO) {
                val fileName = context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                } ?: "document.pdf"
                val hash = CryptoAndPdfUtils.computeUriSha256Hex(context, uri)
                fileName to hash
            }
            isBusyFlow.value = false
            if (sha.isNullOrBlank()) {
                authenticitySearchErrorFlow.value = "تعذر قراءة الملف المختار لحساب بصمة SHA-256."
            } else {
                authenticitySelectedDocNameFlow.value = name
                authenticitySelectedDocSha256Flow.value = sha
                if (currentRefInput.isNotBlank()) {
                    lookupAuthenticity(currentRefInput)
                }
            }
        }
    }

    fun clearSelectedAuthenticityDocument() {
        authenticitySelectedDocNameFlow.value = null
        authenticitySelectedDocSha256Flow.value = null
    }

    fun lookupAuthenticity(refCodeOrUrl: String) {
        val trimmed = refCodeOrUrl.trim()
        if (trimmed.isBlank()) {
            authenticitySearchErrorFlow.value = "أدخل رمز التحقق (مثال: EC-XXXXXXXX) أو الصق الرابط."
            return
        }
        var parsedRef: String? = null
        var presentedHash = authenticityPresentedHashFlow.value
        if (trimmed.contains("://")) {
            val sanitized = DeepLinkSanitizer.parseFromString(trimmed)
            if (sanitized is SanitizedDeepLink.VerifyAuthenticity) {
                parsedRef = sanitized.refCode
                if (!sanitized.presentedHash.isNullOrBlank()) {
                    presentedHash = sanitized.presentedHash
                }
            } else {
                parsedRef = secureIdSdk.qrChallengeEngine.parseQrString(trimmed)?.authenticityRefCode
            }
        } else {
            parsedRef = trimmed.uppercase().takeIf { Regex("^EC-[A-Z0-9-]{4,32}$").matches(it) }
        }
        if (parsedRef.isNullOrBlank()) {
            authenticitySearchErrorFlow.value = "صيغة المرجع غير صالحة. استخدم رمزًا مثل EC-A1B2-C3D4-E5F6."
            return
        }

        val docSha = authenticitySelectedDocSha256Flow.value
        authenticityPresentedHashFlow.value = presentedHash
        isBusyFlow.value = true
        authenticitySearchErrorFlow.value = null
        authenticityResultFlow.value = null
        authenticityReportFlow.value = null
        viewModelScope.launch {
            val report: AuthenticityVerificationReport = if (secureIdSdk.rpClient.isConfigured) {
                secureIdSdk.rpClient.verifyDocumentAuthenticity(
                    refCode = parsedRef,
                    presentedSnapshotHash = presentedHash,
                    documentSha256 = docSha
                ).getOrElse {
                    AgreementIntegrityEngine.evaluateAuthenticity(
                        proof = null,
                        presentedRefCode = parsedRef,
                        presentedSnapshotHash = presentedHash,
                        selectedDocumentSha256 = docSha,
                        isOffline = true
                    )
                }
            } else {
                var fetchFailedOffline = false
                val proof = runCatching {
                    secureIdSdk.agreementApprovalEngine.verifyAuthenticityByRefCode(parsedRef)
                }.onFailure {
                    fetchFailedOffline = true
                }.getOrNull()
                AgreementIntegrityEngine.evaluateAuthenticity(
                    proof = proof,
                    presentedRefCode = parsedRef,
                    presentedSnapshotHash = presentedHash,
                    selectedDocumentSha256 = docSha,
                    isOffline = fetchFailedOffline
                )
            }
            isBusyFlow.value = false
            authenticityReportFlow.value = report
            authenticityResultFlow.value = report.proof
            if (report.verdict == AuthenticityVerdict.NOT_FOUND ||
                report.verdict == AuthenticityVerdict.UNAVAILABLE_OFFLINE
            ) {
                authenticitySearchErrorFlow.value = report.detailAr
            }
        }
    }

    fun clearAuthenticityResult() {
        authenticityResultFlow.value = null
        authenticityReportFlow.value = null
        authenticitySearchErrorFlow.value = null
    }

    fun revokeSession(sessionId: String) {
        if (sessionId == secureIdSdk.sessionSecurityManager.currentSessionId) {
            snackbarMessageFlow.value = "لا يمكن إنهاء الجلسة الحالية من هنا؛ استخدم تسجيل الخروج."
            return
        }
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                secureIdSdk.sessionSecurityManager.revokeSession(currentUserId, sessionId)
            }.onSuccess {
                snackbarMessageFlow.value = "تم إنهاء الجلسة عن بُعد ✓"
            }.onFailure { err ->
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر إنهاء الجلسة."
            }
            isBusyFlow.value = false
        }
    }

    fun acceptPrivacyConsent(retentionDays: Int = privacyConsentFlow.value.retentionDays) {
        viewModelScope.launch {
            val state = runCatching {
                secureIdSdk.privacyConsentManager.acceptConsent(currentUserId, retentionDays)
            }.getOrNull()
            if (state != null) {
                privacyConsentFlow.value = state
                snackbarMessageFlow.value = "تم حفظ موافقة الخصوصية وفترة الاحتفاظ (${state.retentionDays} يومًا) ✓"
            }
        }
    }

    fun updateRetentionDays(days: Int) {
        viewModelScope.launch {
            val state = runCatching {
                secureIdSdk.privacyConsentManager.updateRetentionDays(currentUserId, days)
            }.getOrNull()
            if (state != null) {
                privacyConsentFlow.value = state
                snackbarMessageFlow.value = "تم ضبط الاحتفاظ بسجل الأمان إلى ${state.retentionDays} يومًا ✓"
            }
        }
    }

    fun purgeExpiredAuditLogs() {
        snackbarMessageFlow.value = "سجلات الأمان محمية ضد الحذف من الجهاز؛ تتم إدارة فترة الاحتفاظ خادميًا فقط."
    }

    fun createContractAuthenticityProofAndQr(contract: ContractRecord) {
        isBusyFlow.value = true
        viewModelScope.launch {
            runCatching {
                val snapHash = contract.snapshotHash.takeIf { it.isNotBlank() }
                    ?: secureIdSdk.agreementIntegrityEngine.computeCanonicalSnapshotHash(
                        AgreementCanonicalInput(
                            contractType = contract.contractType,
                            title = contract.title,
                            terms = contract.terms,
                            amount = contract.amount,
                            currency = contract.currency,
                            dueDate = contract.dueDate,
                            version = contract.effectiveVersion,
                            attachmentHashes = contract.attachmentHashes
                        )
                    )
                val proof = secureIdSdk.agreementApprovalEngine.publishAuthenticityProof(
                    contractId = contract.id,
                    agreementTitle = contract.title,
                    contractType = contract.contractType,
                    snapshotHash = snapHash,
                    version = contract.effectiveVersion,
                    status = contract.status,
                    signatureCount = contract.signatureCount,
                    approvalCount = 0L,
                    existingRefCode = contract.authenticityRefCode,
                    revoked = false
                )
                createQrChallenge(
                    purpose = QrChallengePurpose.AGREEMENT_AUTHENTICITY,
                    targetContractId = contract.id,
                    agreementSnapshotHash = snapHash,
                    agreementVersion = contract.effectiveVersion,
                    authenticityRefCode = proof.refCode
                )
            }.onFailure { err ->
                isBusyFlow.value = false
                snackbarMessageFlow.value = err.localizedMessage ?: "تعذر إنشاء رمز التحقق من الوثوقية."
            }
        }
    }

    fun consumeSnackbar() {
        snackbarMessageFlow.value = null
    }

    class Factory(
        private val currentUserId: String,
        private val secureIdSdk: EgyCloudSecureId,
        private val repository: ContractRepository,
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SecurityCenterViewModel(
                currentUserId = currentUserId,
                secureIdSdk = secureIdSdk,
                repository = repository,
                appContext = appContext
            ) as T
        }
    }
}
