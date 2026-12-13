package com.egycloud.secureid

import com.egycloud.secureid.agreement.AgreementApprovalEngine
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.data.RecoveryStateSnapshot
import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.passkey.ServerApproveResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgreementIntegrityApprovalTest {

    private class FakeApprovalStore : SecureIdStore {
        val approvals = mutableListOf<AgreementApprovalRecord>()
        val proofs = linkedMapOf<String, AgreementAuthenticityProof>()

        override suspend fun recordAgreementApproval(approval: AgreementApprovalRecord) {
            approvals.removeAll { it.approvalId == approval.approvalId }
            approvals.add(approval)
        }

        override fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> =
            MutableStateFlow(approvals.filter { it.contractId == contractId })

        override suspend fun supersedeApprovalsForContract(
            contractId: String,
            currentSnapshotHash: String,
            supersededAtMs: Long
        ) {
            for (i in approvals.indices) {
                val rec = approvals[i]
                if (rec.contractId == contractId && rec.status == "ACTIVE" && rec.snapshotHash != currentSnapshotHash) {
                    approvals[i] = rec.copy(status = "SUPERSEDED", supersededAtMs = supersededAtMs)
                }
            }
        }

        override suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof) {
            proofs[proof.refCode] = proof
        }

        override suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof? = proofs[refCode]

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
        override suspend fun createQrChallenge(challenge: QrChallenge) {}
        override suspend fun getQrChallenge(challengeHash: String): QrChallenge? = null
        override suspend fun consumeQrChallengeAtomic(
            challengeHash: String,
            consumerUid: String,
            expectedPurpose: QrChallengePurpose,
            nowMs: Long
        ): QrChallenge = error("unused")
        override suspend fun revokeQrChallenge(challengeHash: String) {}
    }

    @Test
    fun `canonical snapshot hash is deterministic and detects any mutation`() {
        val base = AgreementCanonicalInput(
            contractType = "RENTAL",
            title = "عقد إيجار شقة",
            terms = "يلتزم المستأجر بسداد الإيجار شهريًا.",
            amount = 8500.0,
            currency = "جنيه",
            dueDate = "2026-07-01",
            version = 1L,
            attachmentHashes = listOf("BBBB2222", "aaaa1111")
        )
        val reordered = base.copy(attachmentHashes = listOf("aaaa1111", "bbbb2222"))

        val hash1 = AgreementIntegrityEngine.computeCanonicalSnapshotHash(base)
        val hash2 = AgreementIntegrityEngine.computeCanonicalSnapshotHash(reordered)
        assertEquals(hash1, hash2)

        assertFalse(AgreementIntegrityEngine.detectTamperingOrDrift(hash1, base))
        assertTrue(AgreementIntegrityEngine.detectTamperingOrDrift(hash1, base.copy(amount = 9000.0)))
        assertTrue(AgreementIntegrityEngine.detectTamperingOrDrift(hash1, base.copy(version = 2L)))
        assertTrue(
            AgreementIntegrityEngine.detectTamperingOrDrift(
                hash1,
                base.copy(attachmentHashes = listOf("aaaa1111", "bbbb2222", "cccc3333"))
            )
        )
    }

    private class FakeConfiguredApprovalRpClient(
        private val store: FakeApprovalStore
    ) : PasskeyRpClient {
        override val isConfigured: Boolean = true
        override val relyingPartyId: String = "etafaqna-auth.example.workers.dev"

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

        override suspend fun approveContract(
            firebaseIdToken: String,
            contractId: String,
            authMethod: String,
            approverName: String,
            expectedSnapshotHash: String?,
            expectedVersion: Long?,
            strongAuthGrantId: String?
        ): Result<ServerApproveResult> {
            val hash = expectedSnapshotHash ?: return Result.failure(IllegalArgumentException("MISSING_HASH"))
            val version = expectedVersion ?: 1L
            require(!strongAuthGrantId.isNullOrBlank()) { "STRONG_AUTH_GRANT_REQUIRED" }
            val approval = AgreementApprovalRecord(
                approvalId = "uid_party_a_v$version",
                contractId = contractId,
                uid = "uid_party_a",
                approverName = approverName,
                snapshotHash = hash,
                version = version,
                authMethod = authMethod,
                status = "ACTIVE"
            )
            store.recordAgreementApproval(approval)
            return Result.success(
                ServerApproveResult(
                    approved = true,
                    authoritativeHash = hash,
                    version = version,
                    activeApprovalCount = 1L
                )
            )
        }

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
        ): Result<AgreementAuthenticityProof> {
            val proof = AgreementIntegrityEngine.buildAuthenticityProof(
                contractId = contractId,
                agreementTitle = agreementTitle,
                contractType = contractType,
                snapshotHash = snapshotHash,
                version = 2L,
                status = "PENDING_APPROVALS",
                signatureCount = 1L,
                approvalCount = approvalCount,
                existingRefCode = refCode,
                exportedPdfSha256 = exportedPdfSha256,
                revoked = revoked
            )
            store.upsertAuthenticityProof(proof)
            return Result.success(proof)
        }
    }

    @Test
    fun `explicit approvals invalidate cleanly on content change and publish authenticity proof`() = runTest {
        var now = 1_700_000_000_000L
        val store = FakeApprovalStore()
        val rpClient = FakeConfiguredApprovalRpClient(store)
        val engine = AgreementApprovalEngine(
            store = store,
            rpClient = rpClient,
            nowProvider = { now },
            idTokenProvider = { "mock-firebase-token" }
        )

        val v1Input = AgreementCanonicalInput(
            contractType = "WORK",
            title = "تطوير تطبيق",
            terms = "تسليم المرحلة الأولى",
            amount = 20000.0,
            currency = "جنيه",
            dueDate = "2026-08-01",
            version = 1L,
            attachmentHashes = emptyList()
        )
        val v1Hash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(v1Input)
        val approval = engine.recordExplicitApproval(
            contractId = "c_100",
            uid = "uid_party_a",
            approverName = "Omar",
            canonicalInput = v1Input,
            authMethod = "WEBAUTHN_PASSKEY",
            strongAuthGrantId = "grant_approve_1"
        )
        assertTrue(AgreementIntegrityEngine.isApprovalValidForCurrentContract(approval, v1Hash, 1L))

        val v2Input = v1Input.copy(terms = "تسليم المرحلة الأولى + الثانية", version = 2L)
        val v2Hash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(v2Input)
        assertNotEquals(v1Hash, v2Hash)
        assertFalse(AgreementIntegrityEngine.isApprovalValidForCurrentContract(approval, v2Hash, 2L))

        now += 1000L
        val proof = engine.publishAuthenticityProof(
            contractId = "c_100",
            agreementTitle = v2Input.title,
            contractType = v2Input.contractType,
            snapshotHash = v2Hash,
            version = 2L,
            status = "PENDING_APPROVALS",
            signatureCount = 1L,
            approvalCount = 0L
        )
        assertTrue(proof.refCode.startsWith("EC-"))
        val fetched = engine.verifyAuthenticityByRefCode(proof.refCode)
        assertNotNull(fetched)
        assertEquals(v2Hash, fetched!!.snapshotHash)
    }

    @Test
    fun `agreement engine fails closed when rpClient is unconfigured or strongAuthGrantId is missing`() = runTest {
        val store = FakeApprovalStore()
        val unconfiguredEngine = AgreementApprovalEngine(
            store = store,
            rpClient = null,
            idTokenProvider = { "mock-firebase-token" }
        )
        val sampleInput = AgreementCanonicalInput(
            contractType = "WORK",
            title = "تطوير تطبيق",
            terms = "تسليم المرحلة الأولى",
            amount = 20000.0,
            currency = "جنيه",
            dueDate = "2026-08-01",
            version = 1L,
            attachmentHashes = emptyList()
        )
        var unconfiguredApproveThrew = false
        try {
            unconfiguredEngine.recordExplicitApproval(
                contractId = "c_fail",
                uid = "uid_1",
                approverName = "Omar",
                canonicalInput = sampleInput,
                authMethod = "BIOMETRIC_EXPLICIT",
                strongAuthGrantId = "grant_1"
            )
        } catch (_: IllegalStateException) {
            unconfiguredApproveThrew = true
        }
        assertTrue(unconfiguredApproveThrew)

        var unconfiguredPublishThrew = false
        try {
            unconfiguredEngine.publishAuthenticityProof(
                contractId = "c_fail",
                agreementTitle = sampleInput.title,
                contractType = sampleInput.contractType,
                snapshotHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(sampleInput),
                version = 1L,
                status = "PENDING_APPROVALS",
                signatureCount = 0L,
                approvalCount = 0L
            )
        } catch (_: IllegalStateException) {
            unconfiguredPublishThrew = true
        }
        assertTrue(unconfiguredPublishThrew)

        val configuredEngine = AgreementApprovalEngine(
            store = store,
            rpClient = FakeConfiguredApprovalRpClient(store),
            idTokenProvider = { "mock-firebase-token" }
        )
        var missingGrantThrew = false
        try {
            configuredEngine.recordExplicitApproval(
                contractId = "c_fail",
                uid = "uid_1",
                approverName = "Omar",
                canonicalInput = sampleInput,
                authMethod = "BIOMETRIC_EXPLICIT",
                strongAuthGrantId = null
            )
        } catch (_: IllegalStateException) {
            missingGrantThrew = true
        }
        assertTrue(missingGrantThrew)
        assertTrue(store.approvals.isEmpty())
    }

    @Test
    fun `canonical snapshot normalizes NFC equivalence and resists pipe delimiter injection`() {
        val decomposed = AgreementCanonicalInput(
            contractType = "GENERAL",
            title = "Cafe\u0301 Lease",
            terms = "Pay monthly",
            amount = 1000.0,
            currency = "EGP",
            dueDate = "2027-01-01",
            version = 1L,
            attachmentHashes = emptyList()
        )
        val composed = decomposed.copy(title = "Caf\u00E9 Lease")
        assertEquals(
            AgreementIntegrityEngine.computeCanonicalSnapshotHash(composed),
            AgreementIntegrityEngine.computeCanonicalSnapshotHash(decomposed)
        )

        val splitA = decomposed.copy(title = "Alpha|Beta", terms = "Gamma")
        val splitB = decomposed.copy(title = "Alpha", terms = "Beta|Gamma")
        assertNotEquals(
            AgreementIntegrityEngine.computeCanonicalSnapshotHash(splitA),
            AgreementIntegrityEngine.computeCanonicalSnapshotHash(splitB)
        )
    }

    @Test
    fun `authenticity evaluator does not treat client PDF hashes as proof`() {
        val snap = "a".repeat(64)
        val pdfHash = "b".repeat(64)
        val otherPdfHash = "c".repeat(64)
        val proof = AgreementIntegrityEngine.buildAuthenticityProof(
            contractId = "c_200",
            agreementTitle = "اتفاقية إيجار",
            contractType = "RENTAL",
            snapshotHash = snap,
            exportedPdfSha256 = pdfHash,
            version = 2L,
            status = "SIGNED",
            signatureCount = 2L,
            approvalCount = 2L
        )

        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.UNAVAILABLE_OFFLINE,
            AgreementIntegrityEngine.evaluateAuthenticity(null, proof.refCode, isOffline = true).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.NOT_FOUND,
            AgreementIntegrityEngine.evaluateAuthenticity(null, proof.refCode, isOffline = false).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.RECORD_VERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.DOCUMENT_UNVERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, selectedDocumentSha256 = pdfHash).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.DOCUMENT_UNVERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, selectedDocumentSha256 = otherPdfHash).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.PARTIAL_SNAPSHOT_MATCH,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, presentedSnapshotHash = snap.take(12)).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.AGREEMENT_SUPERSEDED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, presentedSnapshotHash = snap.take(12) + "b".repeat(52)).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.RECORD_VERIFIED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, presentedSnapshotHash = snap).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.AGREEMENT_SUPERSEDED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof, proof.refCode, presentedVersion = 1L).verdict
        )
        assertEquals(
            com.egycloud.secureid.model.AuthenticityVerdict.AGREEMENT_REVOKED,
            AgreementIntegrityEngine.evaluateAuthenticity(proof.copy(revoked = true), proof.refCode).verdict
        )
    }
}
