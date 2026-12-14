package com.egycloud.secureid

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.egycloud.secureid.agreement.AgreementApprovalEngine
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.data.RecoveryStateSnapshot
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrChallengeStatus
import com.egycloud.secureid.model.QrPayload
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.passkey.PasskeyManager
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.passkey.ServerApproveResult
import com.egycloud.secureid.passkey.ServerQrChallengeResult
import com.egycloud.secureid.qr.QrChallengeEngine
import com.egycloud.secureid.session.ServerStrongAuthGrant
import com.egycloud.secureid.session.SessionSecurityManager
import com.example.data.ContractRecord
import com.example.data.ContractSignature
import com.example.ui.ContractDetailViewModel
import com.example.util.AgreementFormatters
import com.example.util.DeepLinkSanitizer
import com.example.util.SanitizedDeepLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FailClosedAndParitySecurityTest {

    private class RecordingSpyStore : SecureIdStore {
        var renameCalls = 0
        var revokeCalls = 0
        var qrCreateCalls = 0
        var qrConsumeCalls = 0
        var approvalWriteCalls = 0
        var authenticityWriteCalls = 0
        val upsertedSessions = mutableListOf<SecuritySession>()

        override fun observeCredentials(uid: String): Flow<List<PasskeyCredentialRecord>> = emptyFlow()
        override suspend fun saveCredential(record: PasskeyCredentialRecord) {}
        override suspend fun renameCredential(uid: String, credentialId: String, newLabel: String) {
            renameCalls++
        }
        override suspend fun revokeCredential(uid: String, credentialId: String, revokedAtMs: Long) {
            revokeCalls++
        }
        override fun observeSessions(uid: String): Flow<List<SecuritySession>> = emptyFlow()
        override suspend fun upsertSession(session: SecuritySession) {
            upsertedSessions.add(session)
        }
        override suspend fun revokeSession(uid: String, sessionId: String, revokedAtMs: Long, reason: String) {}
        override fun observeAuditEvents(uid: String): Flow<List<SecurityAuditEvent>> = emptyFlow()
        override suspend fun appendAuditEvent(event: SecurityAuditEvent) {}
        override suspend fun purgeOldAuditEvents(uid: String, olderThanMs: Long): Int = 0
        override fun observeRecoveryDocument(uid: String): Flow<RecoveryStateSnapshot> = emptyFlow()
        override suspend fun saveTotpMetadata(uid: String, config: TotpConfig) {}
        override suspend fun disableTotpMetadata(uid: String) {}
        override suspend fun saveRecoveryCodeHashes(uid: String, entries: List<RecoveryCodeHashEntry>, generatedAtMs: Long) {}
        override suspend fun markRecoveryCodeUsed(uid: String, codeId: String, usedAtMs: Long) {}
        override suspend fun savePrivacyConsent(uid: String, consent: PrivacyConsentState) {}
        override suspend fun createQrChallenge(challenge: QrChallenge) {
            qrCreateCalls++
        }
        override suspend fun getQrChallenge(challengeHash: String): QrChallenge? = null
        override suspend fun consumeQrChallengeAtomic(
            challengeHash: String,
            consumerUid: String,
            expectedPurpose: QrChallengePurpose,
            nowMs: Long
        ): QrChallenge {
            qrConsumeCalls++
            return QrChallenge()
        }
        override suspend fun revokeQrChallenge(challengeHash: String) {}
        override suspend fun recordAgreementApproval(approval: AgreementApprovalRecord) {
            approvalWriteCalls++
        }
        override fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> = emptyFlow()
        override suspend fun supersedeApprovalsForContract(contractId: String, currentSnapshotHash: String, supersededAtMs: Long) {}
        override suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof) {
            authenticityWriteCalls++
        }
        override suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof? = null
    }

    private class FailingConfiguredRpClient : PasskeyRpClient {
        override val isConfigured: Boolean = true
        override val relyingPartyId: String = "etafaqna-auth.example.workers.dev"

        override suspend fun fetchRegistrationOptions(firebaseIdToken: String, label: String): Result<String> =
            Result.failure(IllegalStateException("WORKER_DOWN"))
        override suspend fun verifyRegistration(
            firebaseIdToken: String,
            registrationResponseJson: String,
            label: String
        ): Result<PasskeyCredentialRecord> = Result.failure(IllegalStateException("WORKER_DOWN"))
        override suspend fun fetchAuthenticationOptions(firebaseIdToken: String): Result<String> =
            Result.failure(IllegalStateException("WORKER_DOWN"))
        override suspend fun verifyAuthentication(
            firebaseIdToken: String,
            authenticationResponseJson: String
        ): Result<String> = Result.failure(IllegalStateException("WORKER_DOWN"))
        override suspend fun renameCredential(firebaseIdToken: String, credentialId: String, label: String): Result<Unit> =
            Result.failure(IllegalStateException("WORKER_503"))
        override suspend fun revokeCredential(firebaseIdToken: String, credentialId: String): Result<Unit> =
            Result.failure(IllegalStateException("WORKER_503"))
        override suspend fun createQrChallenge(
            firebaseIdToken: String,
            purpose: String,
            targetContractId: String?,
            targetSessionId: String?,
            agreementSnapshotHash: String?,
            agreementVersion: Long?,
            ttlSeconds: Long
        ): Result<ServerQrChallengeResult> = Result.failure(IllegalStateException("WORKER_503"))
        override suspend fun consumeQrChallenge(
            firebaseIdToken: String,
            token: String,
            expectedPurpose: String,
            strongAuthGrantId: String?
        ): Result<ServerQrChallengeResult> = Result.failure(IllegalStateException("WORKER_409"))
        override suspend fun approveContract(
            firebaseIdToken: String,
            contractId: String,
            authMethod: String,
            approverName: String,
            expectedSnapshotHash: String?,
            expectedVersion: Long?,
            strongAuthGrantId: String?
        ): Result<ServerApproveResult> = Result.failure(IllegalStateException("WORKER_403"))
        override suspend fun publishAuthenticity(
            firebaseIdToken: String,
            refCode: String,
            contractId: String,
            agreementTitle: String,
            contractType: String,
            snapshotHash: String,
            exportedPdfSha256: String?,
            approvalCount: Long,
            revoked: Boolean
        ): Result<AgreementAuthenticityProof> = Result.failure(IllegalStateException("WORKER_503"))
    }

    @Test
    fun `android V3 canonical snapshot hash matches Cloudflare Worker golden vector byte-for-byte`() {
        val input = AgreementCanonicalInput(
            contractType = "PROMISSORY_NOTE",
            title = "اتفاقية إيجار شقة",
            terms = "يلتزم الطرف الثاني بسداد 5000 جنيه شهريًا.",
            amount = 5000.0,
            currency = "جنيه",
            dueDate = "2027-01-15",
            version = 1L,
            attachmentHashes = listOf("bbbb".repeat(16), "aaaa".repeat(16))
        )
        val actualHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(input)
        assertEquals(
            "9f7d0dd3ca2c4267f48eaef0b92edc69c868384919d5bf33a9eaeb930081b103",
            actualHash
        )
    }

    @Test
    fun `multi-PDF history is retained but never treated as proof`() {
        val h1 = "11".repeat(32)
        val h2 = "22".repeat(32)
        val h3 = "33".repeat(32)
        val proof1 = AgreementIntegrityEngine.buildAuthenticityProof(
            contractId = "c1",
            agreementTitle = "عقد",
            contractType = "SALE",
            snapshotHash = "aa".repeat(32),
            version = 1L,
            status = "SIGNED",
            signatureCount = 2L,
            approvalCount = 2L,
            exportedPdfSha256 = h1
        )
        val proof2 = AgreementIntegrityEngine.buildAuthenticityProof(
            contractId = "c1",
            agreementTitle = "عقد",
            contractType = "SALE",
            snapshotHash = "aa".repeat(32),
            version = 1L,
            status = "SIGNED",
            signatureCount = 2L,
            approvalCount = 2L,
            exportedPdfSha256 = h2,
            exportedPdfSha256History = proof1.exportedPdfSha256History
        )

        assertEquals(listOf(h1, h2), proof2.exportedPdfSha256History)
        assertEquals(
            AuthenticityVerdict.DOCUMENT_UNVERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof2, proof2.refCode, selectedDocumentSha256 = h1).verdict
        )
        assertEquals(
            AuthenticityVerdict.DOCUMENT_UNVERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof2, proof2.refCode, selectedDocumentSha256 = h2).verdict
        )
        assertEquals(
            AuthenticityVerdict.DOCUMENT_UNVERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof2, proof2.refCode, selectedDocumentSha256 = h3).verdict
        )
    }

    @Test
    fun `all security operations FAIL CLOSED and never mutate Firestore when RP is configured and fails`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val spyStore = RecordingSpyStore()
        val failingRp = FailingConfiguredRpClient()
        val tokenProvider: suspend () -> String? = { "mock-firebase-id-token" }

        val passkeyManager = PasskeyManager(
            context = context,
            store = spyStore,
            rpClient = failingRp,
            idTokenProvider = tokenProvider
        )
        var renameThrew = false
        try {
            passkeyManager.renameCredential("u1", "webauthn_cred_1", "New Label")
        } catch (_: IllegalStateException) {
            renameThrew = true
        }
        assertTrue(renameThrew)
        assertEquals(0, spyStore.renameCalls)

        var revokeThrew = false
        try {
            passkeyManager.revokeCredential("u1", "webauthn_cred_1")
        } catch (_: IllegalStateException) {
            revokeThrew = true
        }
        assertTrue(revokeThrew)
        assertEquals(0, spyStore.revokeCalls)

        val qrEngine = QrChallengeEngine(
            store = spyStore,
            rpBaseUrl = "https://etafaqna-auth.example.workers.dev",
            rpClient = failingRp,
            idTokenProvider = tokenProvider
        )
        var qrCreateThrew = false
        try {
            qrEngine.createAndPersistChallenge(
                purpose = QrChallengePurpose.AGREEMENT_APPROVAL,
                issuerUid = "u1",
                issuerDisplayName = "User 1",
                targetContractId = "c1"
            )
        } catch (_: IllegalStateException) {
            qrCreateThrew = true
        }
        assertTrue(qrCreateThrew)
        assertEquals(0, spyStore.qrCreateCalls)

        val qrConsumeRes = qrEngine.consumeChallenge(
            payload = QrPayload(
                purpose = QrChallengePurpose.AGREEMENT_APPROVAL,
                token = "tok_1234567890abcdef",
                challengeHash = "aa".repeat(32)
            ),
            consumerUid = "u2",
            strongAuthGrantId = "grant_1"
        )
        assertTrue(qrConsumeRes.isFailure)
        assertEquals(0, spyStore.qrConsumeCalls)

        val approvalEngine = AgreementApprovalEngine(
            store = spyStore,
            rpClient = failingRp,
            idTokenProvider = tokenProvider
        )
        var approveThrew = false
        try {
            approvalEngine.recordExplicitApproval(
                contractId = "c1",
                uid = "u1",
                approverName = "User 1",
                canonicalInput = AgreementCanonicalInput("SALE", "Test", "Terms", 100.0, "EGP", null, 1L, emptyList()),
                authMethod = "WEBAUTHN_PASSKEY",
                strongAuthGrantId = "grant_2"
            )
        } catch (_: IllegalStateException) {
            approveThrew = true
        }
        assertTrue(approveThrew)
        assertEquals(0, spyStore.approvalWriteCalls)

        var publishThrew = false
        try {
            approvalEngine.publishAuthenticityProof(
                contractId = "c1",
                agreementTitle = "Test",
                contractType = "SALE",
                snapshotHash = "aa".repeat(32),
                version = 1L,
                status = "PENDING_APPROVALS",
                signatureCount = 0L,
                approvalCount = 0L
            )
        } catch (_: IllegalStateException) {
            publishThrew = true
        }
        assertTrue(publishThrew)
        assertEquals(0, spyStore.authenticityWriteCalls)
    }

    @Test
    fun `configurable RP links fall back to etafaqna scheme without custom domain and allow configured workers host`() {
        val blankProof = AgreementAuthenticityProof(
            refCode = "EC-1111-2222-3333",
            snapshotHash = "abcdef1234567890".repeat(4)
        )
        assertEquals(
            "etafaqna://verify?ref=EC-1111-2222-3333&h=${blankProof.snapshotHash}",
            blankProof.buildVerifyUrl("")
        )
        assertEquals(
            "https://my-rp.workers.dev/verify?ref=EC-1111-2222-3333&h=${blankProof.snapshotHash}",
            blankProof.buildVerifyUrl("https://my-rp.workers.dev/")
        )
        assertEquals("etafaqna://join?code=ABC12345", AgreementFormatters.buildSecureInviteLink("ABC12345", ""))
        assertEquals(
            "https://my-rp.workers.dev/join?code=ABC12345",
            AgreementFormatters.buildSecureInviteLink("ABC12345", "https://my-rp.workers.dev")
        )

        val hosts = setOf("etafaqna.app", "my-rp.workers.dev")
        val roundTrip = DeepLinkSanitizer.parseFromString(
            blankProof.buildVerifyUrl("https://my-rp.workers.dev/"),
            allowedAppLinkHosts = hosts
        ) as SanitizedDeepLink.VerifyAuthenticity
        assertEquals(blankProof.snapshotHash, roundTrip.presentedHash)

        // Existing short-hash links must still open as partial references.
        val verifiedWorkerLink = DeepLinkSanitizer.parseFromString(
            "https://my-rp.workers.dev/verify?ref=EC-1111-2222-3333&h=abcdef123456",
            allowedAppLinkHosts = hosts
        )
        assertNotNull(verifiedWorkerLink)
        assertTrue(verifiedWorkerLink is SanitizedDeepLink.VerifyAuthenticity)
        assertTrue(verifiedWorkerLink!!.isVerifiedAppLink)

        val customSchemeLink = DeepLinkSanitizer.parseFromString(
            "etafaqna://verify?ref=EC-1111-2222-3333&h=abcdef123456",
            allowedAppLinkHosts = hosts
        )
        assertNotNull(customSchemeLink)
        assertFalse(customSchemeLink!!.isVerifiedAppLink)
    }

    @Test
    fun `local BiometricPrompt freshness NEVER creates a server Strong-Auth Grant and grants are single-use`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var now = 1_700_000_000_000L
        val sessionManager = SessionSecurityManager(
            context = context,
            store = RecordingSpyStore(),
            nowProvider = { now }
        )

        sessionManager.markFreshAuthenticationCompleted()
        assertTrue(sessionManager.isFreshlyAuthenticated())
        assertNull(sessionManager.peekValidServerStrongAuthGrant())
        assertNull(sessionManager.consumeServerStrongAuthGrant())

        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_server_123",
                authMethod = "WEBAUTHN_PASSKEY",
                expiresAtMs = now + 60_000L,
                credentialId = "cred_1"
            )
        )
        assertNotNull(sessionManager.peekValidServerStrongAuthGrant())
        val consumedOnce = sessionManager.consumeServerStrongAuthGrant()
        assertEquals("grant_server_123", consumedOnce?.grantId)
        // Second consumption MUST return null (strictly single-use)
        assertNull(sessionManager.consumeServerStrongAuthGrant())

        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_expiring",
                authMethod = "SERVER_TOTP",
                expiresAtMs = now + 5_000L
            )
        )
        now += 6_000L
        assertNull(sessionManager.peekValidServerStrongAuthGrant())
    }

    @Test
    fun `scoped StrongAuthGrant enforces exact action, contract, version, hash, session and blocks RECOVERY_CODE when disallowed`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_700_000_000_000L
        val sessionManager = SessionSecurityManager(
            context = context,
            store = RecordingSpyStore(),
            nowProvider = { now }
        )
        val sid = sessionManager.currentSessionId

        // RECOVERY_CODE grant is rejected when allowRecoveryCode = false (contract approve/sign & peer QR)
        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_rec_1",
                authMethod = "RECOVERY_CODE",
                expiresAtMs = now + 60_000L,
                boundAction = "CONTRACT_APPROVE",
                boundTargetId = "c_1",
                boundContractVersion = 1L,
                boundSnapshotHash = "aa".repeat(32),
                boundSessionId = sid
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CONTRACT_APPROVE",
                expectedTargetId = "c_1",
                expectedContractVersion = 1L,
                expectedSnapshotHash = "aa".repeat(32),
                allowRecoveryCode = false
            )
        )
        assertNotNull(sessionManager.consumeMatchingServerStrongAuthGrant(allowRecoveryCode = true))

        // Scoped WEBAUTHN_PASSKEY grant rejects mismatched action/target/version/hash/session and accepts exact match
        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_bound_1",
                authMethod = "WEBAUTHN_PASSKEY",
                expiresAtMs = now + 60_000L,
                boundAction = "CONTRACT_SIGN",
                boundTargetId = "c_1",
                boundContractVersion = 2L,
                boundSnapshotHash = "bb".repeat(32),
                boundSessionId = sid
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CONTRACT_APPROVE",
                expectedTargetId = "c_1",
                expectedContractVersion = 2L,
                expectedSnapshotHash = "bb".repeat(32),
                allowRecoveryCode = false
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CONTRACT_SIGN",
                expectedTargetId = "c_other",
                expectedContractVersion = 2L,
                expectedSnapshotHash = "bb".repeat(32),
                allowRecoveryCode = false
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CONTRACT_SIGN",
                expectedTargetId = "c_1",
                expectedContractVersion = 1L,
                expectedSnapshotHash = "bb".repeat(32),
                allowRecoveryCode = false
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CONTRACT_SIGN",
                expectedTargetId = "c_1",
                expectedContractVersion = 2L,
                expectedSnapshotHash = "cc".repeat(32),
                allowRecoveryCode = false
            )
        )
        val matched = sessionManager.consumeMatchingServerStrongAuthGrant(
            expectedAction = "CONTRACT_SIGN",
            expectedTargetId = "c_1",
            expectedContractVersion = 2L,
            expectedSnapshotHash = "BB".repeat(32),
            allowRecoveryCode = false
        )
        assertEquals("grant_bound_1", matched?.grantId)
        assertNull(sessionManager.peekValidServerStrongAuthGrant())
    }

    @Test
    fun `filterCurrentVersionSignatures excludes superseded v1 signatures after v2 attachment bump`() {
        val v1Hash = "11".repeat(32)
        val v2Hash = "22".repeat(32)
        val v1Contract = ContractRecord(
            id = "c_ver",
            snapshotHash = v1Hash,
            version = 1L
        )
        val v2Contract = ContractRecord(
            id = "c_ver",
            snapshotHash = v2Hash,
            version = 2L
        )
        val sigAliceV1 = ContractSignature(
            userId = "alice",
            signerName = "Alice",
            contractHashAtSigning = v1Hash,
            acceptedTerms = true,
            contractVersion = 1L
        )
        val sigBobLegacyNullVer = ContractSignature(
            userId = "bob",
            signerName = "Bob",
            contractHashAtSigning = v1Hash,
            acceptedTerms = true,
            contractVersion = null
        )
        val sigAliceV2 = ContractSignature(
            userId = "alice",
            signerName = "Alice",
            contractHashAtSigning = v2Hash,
            acceptedTerms = true,
            contractVersion = 2L
        )

        assertEquals(
            2,
            ContractDetailViewModel.filterCurrentVersionSignatures(listOf(sigAliceV1, sigBobLegacyNullVer), v1Contract).size
        )

        val currentOnV2 = ContractDetailViewModel.filterCurrentVersionSignatures(
            listOf(sigAliceV1, sigBobLegacyNullVer),
            v2Contract
        )
        assertEquals(0, currentOnV2.size)

        val afterAliceResignedV2 = ContractDetailViewModel.filterCurrentVersionSignatures(
            listOf(sigAliceV2, sigBobLegacyNullVer),
            v2Contract
        )
        assertEquals(listOf(sigAliceV2), afterAliceResignedV2)
    }

    @Test
    fun `session heartbeat persists original createdAtMs and cross-device QR uses deterministic xdev prefix`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val spyStore = RecordingSpyStore()
        var now = 1_700_000_000_000L
        val sessionManager = SessionSecurityManager(
            context = context,
            store = spyStore,
            nowProvider = { now }
        )

        val firstSession = sessionManager.registerOrHeartbeatCurrentSession(uid = "alice_s", isNewSignIn = true)
        assertEquals(now, firstSession.createdAtMs)
        assertEquals(now, firstSession.lastActiveAtMs)

        now += 120_000L
        val heartbeatSession = sessionManager.registerOrHeartbeatCurrentSession(uid = "alice_s", isNewSignIn = false)
        assertEquals(firstSession.createdAtMs, heartbeatSession.createdAtMs)
        assertEquals(now, heartbeatSession.lastActiveAtMs)

        val qrHash = "abcd1234ef567890".repeat(4)
        sessionManager.authorizeCrossDeviceSessionFromQr(
            uid = "alice_s",
            challenge = QrChallenge(
                challengeHash = qrHash,
                purpose = QrChallengePurpose.CROSS_DEVICE_SESSION_AUTH.wireValue,
                issuerUid = "alice_s",
                issuerDisplayName = "Tablet"
            )
        )
        val xdev = spyStore.upsertedSessions.last()
        assertEquals("xdev_${qrHash.take(12)}", xdev.sessionId)
        assertEquals("QR_CROSS_DEVICE_AUTH", xdev.authMethod)
    }

    @Test
    fun `CREDENTIAL_MANAGE grant rejects RECOVERY_CODE and enforces boundTargetId`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_700_000_000_000L
        val sessionManager = SessionSecurityManager(
            context = context,
            store = RecordingSpyStore(),
            nowProvider = { now }
        )
        val sid = sessionManager.currentSessionId

        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_rec_manage",
                authMethod = "RECOVERY_CODE",
                expiresAtMs = now + 60_000L,
                boundAction = "CREDENTIAL_MANAGE",
                boundSessionId = sid
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CREDENTIAL_MANAGE",
                allowRecoveryCode = false
            )
        )

        sessionManager.recordServerStrongAuthGrant(
            ServerStrongAuthGrant(
                grantId = "grant_passkey_manage",
                authMethod = "WEBAUTHN_PASSKEY",
                expiresAtMs = now + 60_000L,
                boundAction = "CREDENTIAL_MANAGE",
                boundTargetId = "cred_target_1",
                boundSessionId = sid
            )
        )
        assertNull(
            sessionManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = "CREDENTIAL_MANAGE",
                expectedTargetId = "cred_other",
                allowRecoveryCode = false
            )
        )
        val ok = sessionManager.consumeMatchingServerStrongAuthGrant(
            expectedAction = "CREDENTIAL_MANAGE",
            expectedTargetId = "cred_target_1",
            allowRecoveryCode = false
        )
        assertEquals("grant_passkey_manage", ok?.grantId)
    }

    @Test
    fun `production applicationId stays intact while staging isolation BuildConfig flag defaults false`() {
        assertEquals("com.aistudio.etafaqna.rqmxkp", com.example.BuildConfig.APPLICATION_ID)
        assertEquals(false, com.example.BuildConfig.IS_STAGING_BUILD)
    }
}

