package com.egycloud.secureid

import com.egycloud.secureid.data.RecoveryStateSnapshot
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrChallengeStatus
import com.egycloud.secureid.model.QrConsumeValidationResult
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.passkey.ServerQrChallengeResult
import com.egycloud.secureid.qr.QrChallengeEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QrChallengeEngineTest {

    private class FakeQrStore : SecureIdStore {
        val challenges = linkedMapOf<String, QrChallenge>()

        override suspend fun createQrChallenge(challenge: QrChallenge) {
            challenges[challenge.challengeHash] = challenge.copy(tokenForCreatorQrOnly = "")
        }

        override suspend fun getQrChallenge(challengeHash: String): QrChallenge? = challenges[challengeHash]

        override suspend fun consumeQrChallengeAtomic(
            challengeHash: String,
            consumerUid: String,
            expectedPurpose: QrChallengePurpose,
            nowMs: Long
        ): QrChallenge {
            val existing = challenges[challengeHash] ?: error("NOT_FOUND")
            require(existing.purpose == expectedPurpose.wireValue) { "PURPOSE_MISMATCH" }
            require(existing.status == QrChallengeStatus.ACTIVE.wireValue) { "ALREADY_CONSUMED_OR_REVOKED" }
            require(!existing.isExpiredAt(nowMs)) { "EXPIRED" }
            val updated = existing.copy(
                status = QrChallengeStatus.CONSUMED.wireValue,
                consumedAtMs = nowMs,
                consumedByUid = consumerUid
            )
            challenges[challengeHash] = updated
            return updated
        }

        override suspend fun revokeQrChallenge(challengeHash: String) {
            challenges[challengeHash]?.let {
                challenges[challengeHash] = it.copy(status = QrChallengeStatus.REVOKED.wireValue)
            }
        }

        override fun observeCredentials(uid: String): Flow<List<PasskeyCredentialRecord>> = emptyFlow()
        override suspend fun saveCredential(record: PasskeyCredentialRecord) {}
        override suspend fun renameCredential(uid: String, credentialId: String, newLabel: String) {}
        override suspend fun revokeCredential(uid: String, credentialId: String, revokedAtMs: Long) {}
        override fun observeSessions(uid: String): Flow<List<SecuritySession>> = emptyFlow()
        override suspend fun upsertSession(session: SecuritySession) {}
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
        override suspend fun recordAgreementApproval(approval: AgreementApprovalRecord) {}
        override fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> = emptyFlow()
        override suspend fun supersedeApprovalsForContract(contractId: String, currentSnapshotHash: String, supersededAtMs: Long) {}
        override suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof) {}
        override suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof? = null
    }

    private class FakeConfiguredQrRpClient(
        private val store: FakeQrStore,
        private val nowProvider: () -> Long,
        private val actorUidProvider: () -> String
    ) : PasskeyRpClient {
        override val isConfigured: Boolean = true
        override val relyingPartyId: String = "etafaqna-auth.example.workers.dev"
        private val random = SecureRandom()

        override suspend fun fetchRegistrationOptions(firebaseIdToken: String, label: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun verifyRegistration(
            firebaseIdToken: String,
            registrationResponseJson: String,
            label: String
        ): Result<PasskeyCredentialRecord> = Result.failure(UnsupportedOperationException())

        override suspend fun fetchAuthenticationOptions(firebaseIdToken: String): Result<String> =
            Result.failure(UnsupportedOperationException())

        override suspend fun verifyAuthentication(
            firebaseIdToken: String,
            authenticationResponseJson: String
        ): Result<String> = Result.failure(UnsupportedOperationException())

        private fun sha256Hex(raw: String): String = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        override suspend fun createQrChallenge(
            firebaseIdToken: String,
            purpose: String,
            targetContractId: String?,
            targetSessionId: String?,
            agreementSnapshotHash: String?,
            agreementVersion: Long?,
            ttlSeconds: Long
        ): Result<ServerQrChallengeResult> {
            val bytes = ByteArray(20).also { random.nextBytes(it) }
            val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            val hash = sha256Hex(token)
            val now = nowProvider()
            val expiresAt = now + ttlSeconds * 1000L
            store.createQrChallenge(
                QrChallenge(
                    challengeHash = hash,
                    purpose = purpose,
                    issuerUid = actorUidProvider(),
                    targetContractId = targetContractId,
                    targetSessionId = targetSessionId,
                    agreementSnapshotHash = agreementSnapshotHash,
                    agreementVersion = agreementVersion,
                    status = QrChallengeStatus.ACTIVE.wireValue,
                    createdAtMs = now,
                    expiresAtMs = expiresAt
                )
            )
            return Result.success(
                ServerQrChallengeResult(
                    challengeHash = hash,
                    token = token,
                    expiresAtMs = expiresAt,
                    purpose = purpose,
                    issuerUid = actorUidProvider(),
                    targetContractId = targetContractId,
                    targetSessionId = targetSessionId,
                    agreementSnapshotHash = agreementSnapshotHash,
                    agreementVersion = agreementVersion
                )
            )
        }

        override suspend fun consumeQrChallenge(
            firebaseIdToken: String,
            token: String,
            expectedPurpose: String,
            strongAuthGrantId: String?
        ): Result<ServerQrChallengeResult> = runCatching {
            val hash = sha256Hex(token.trim())
            val existing = store.getQrChallenge(hash) ?: error("NOT_FOUND")
            val purpose = QrChallengePurpose.fromWire(expectedPurpose) ?: error("BAD_PURPOSE")
            if (purpose.requiresFreshAuthToConsume) {
                require(!strongAuthGrantId.isNullOrBlank()) { "STRONG_AUTH_GRANT_REQUIRED" }
            }
            val actor = actorUidProvider()
            require(existing.issuerUid != actor) { "QR_SELF_SCAN_FORBIDDEN" }
            val consumed = store.consumeQrChallengeAtomic(hash, actor, purpose, nowProvider())
            ServerQrChallengeResult(
                challengeHash = consumed.challengeHash,
                expiresAtMs = consumed.expiresAtMs,
                purpose = consumed.purpose,
                issuerUid = consumed.issuerUid,
                targetContractId = consumed.targetContractId,
                targetSessionId = consumed.targetSessionId,
                agreementSnapshotHash = consumed.agreementSnapshotHash,
                agreementVersion = consumed.agreementVersion
            )
        }

        override suspend fun revokeQrChallenge(
            firebaseIdToken: String,
            challengeHash: String
        ): Result<Unit> = runCatching {
            val existing = store.getQrChallenge(challengeHash) ?: error("NOT_FOUND")
            require(existing.issuerUid == actorUidProvider()) { "FORBIDDEN" }
            store.revokeQrChallenge(challengeHash)
        }
    }

    @Test
    fun `qr challenge stores sha256 hash only and contains zero PII in URI`() = runTest {
        val now = 1_700_000_000_000L
        val store = FakeQrStore()
        val rpClient = FakeConfiguredQrRpClient(store, { now }, { "uid_issuer_secret" })
        val engine = QrChallengeEngine(
            store = store,
            rpBaseUrl = "https://etafaqna-auth.example.workers.dev",
            rpClient = rpClient,
            nowProvider = { now },
            idTokenProvider = { "mock-firebase-token" }
        )

        val ch = engine.createAndPersistChallenge(
            purpose = QrChallengePurpose.AGREEMENT_INVITATION,
            issuerUid = "uid_issuer_secret",
            issuerDisplayName = "Ahmed Hassan",
            targetContractId = "contract_42",
            targetInviteCode = "INV-1234"
        )

        assertTrue(ch.tokenForCreatorQrOnly.length >= 26)
        assertNotEquals(ch.tokenForCreatorQrOnly, ch.challengeHash)
        assertEquals("", store.challenges[ch.challengeHash]?.tokenForCreatorQrOnly)

        val uri = engine.buildChallengePayloadUri(
            purpose = QrChallengePurpose.AGREEMENT_INVITATION,
            token = ch.tokenForCreatorQrOnly
        )
        assertFalse(uri.contains("Ahmed Hassan"))
        assertFalse(uri.contains("uid_issuer_secret"))
        assertFalse(uri.contains("contract_42"))

        val parsed = engine.parseQrString(uri)
        assertNotNull(parsed)
        assertEquals(QrChallengePurpose.AGREEMENT_INVITATION, parsed!!.purpose)
        assertEquals(ch.challengeHash, parsed.challengeHash)
    }

    @Test
    fun `qr challenge enforces single use replay rejection expiry revocation and fail-closed without RP`() = runTest {
        var now = 1_700_000_000_000L
        var actorUid = "uid_1"
        val store = FakeQrStore()
        val rpClient = FakeConfiguredQrRpClient(store, { now }, { actorUid })
        val engine = QrChallengeEngine(
            store = store,
            rpBaseUrl = "https://etafaqna-auth.example.workers.dev",
            rpClient = rpClient,
            nowProvider = { now },
            idTokenProvider = { "mock-firebase-token" }
        )

        val ch = engine.createAndPersistChallenge(
            purpose = QrChallengePurpose.AGREEMENT_APPROVAL,
            issuerUid = "uid_1",
            issuerDisplayName = "User 1",
            targetContractId = "c_99"
        )
        val uri = engine.buildChallengePayloadUri(QrChallengePurpose.AGREEMENT_APPROVAL, ch.tokenForCreatorQrOnly)

        // Wrong purpose check
        val mismatch = engine.validateChallengeLocally(
            challenge = ch,
            payload = engine.parseQrString(uri)!!,
            expectedPurpose = QrChallengePurpose.CROSS_DEVICE_SESSION_AUTH
        )
        assertTrue(mismatch is QrConsumeValidationResult.Invalid)
        assertEquals("PURPOSE_MISMATCH", (mismatch as QrConsumeValidationResult.Invalid).code)

        // Sensitive QR consume WITHOUT strongAuthGrantId must fail closed
        val firstInspect = engine.inspectScannedQr(uri)
        assertTrue(firstInspect is QrConsumeValidationResult.Valid)
        val payload = (firstInspect as QrConsumeValidationResult.Valid).payload
        actorUid = "uid_2"
        assertTrue(engine.consumeChallenge(payload, "uid_2", strongAuthGrantId = null).isFailure)

        // Valid single-use consume WITH strongAuthGrantId
        val consumed = engine.consumeChallenge(payload, "uid_2", strongAuthGrantId = "grant_qr_1")
        assertTrue(consumed.isSuccess)

        // Replay must fail
        assertTrue(engine.consumeChallenge(payload, "uid_3", strongAuthGrantId = "grant_qr_2").isFailure)

        // Expiry rejection
        actorUid = "uid_1"
        val ch2 = engine.createAndPersistChallenge(
            purpose = QrChallengePurpose.IN_PERSON_CONFIRMATION,
            issuerUid = "uid_1",
            issuerDisplayName = "User 1"
        )
        val uri2 = engine.buildChallengePayloadUri(QrChallengePurpose.IN_PERSON_CONFIRMATION, ch2.tokenForCreatorQrOnly)
        val parsed2 = engine.parseQrString(uri2)!!
        now += 121_000L
        actorUid = "uid_2"
        assertTrue(engine.consumeChallenge(parsed2, "uid_2", strongAuthGrantId = "grant_qr_3").isFailure)

        // Revocation rejection
        actorUid = "uid_1"
        val ch3 = engine.createAndPersistChallenge(
            purpose = QrChallengePurpose.AGREEMENT_INVITATION,
            issuerUid = "uid_1",
            issuerDisplayName = "User 1"
        )
        val uri3 = engine.buildChallengePayloadUri(QrChallengePurpose.AGREEMENT_INVITATION, ch3.tokenForCreatorQrOnly)
        val parsed3 = engine.parseQrString(uri3)!!
        engine.revokeChallenge(ch3.challengeHash)
        actorUid = "uid_2"
        assertTrue(engine.consumeChallenge(parsed3, "uid_2").isFailure)

        // Unconfigured RP engine MUST fail closed on create, inspect, consume, and revoke
        val unconfiguredEngine = QrChallengeEngine(
            store = store,
            rpBaseUrl = "",
            rpClient = null,
            nowProvider = { now },
            idTokenProvider = { "mock-firebase-token" }
        )
        var createThrew = false
        try {
            unconfiguredEngine.createAndPersistChallenge(QrChallengePurpose.AGREEMENT_INVITATION, "uid_1", "User 1")
        } catch (_: IllegalStateException) {
            createThrew = true
        }
        assertTrue(createThrew)
        val inspectUnconfigured = unconfiguredEngine.inspectScannedQr(uri3)
        assertTrue(inspectUnconfigured is QrConsumeValidationResult.Invalid)
        assertEquals("RP_UNCONFIGURED", (inspectUnconfigured as QrConsumeValidationResult.Invalid).code)
        assertTrue(unconfiguredEngine.consumeChallenge(parsed3, "uid_2").isFailure)

        assertNull(engine.parseQrString("https://evil.example/phish?t=123"))
    }
}
