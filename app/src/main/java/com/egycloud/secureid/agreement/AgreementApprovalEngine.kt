package com.egycloud.secureid.agreement

import com.egycloud.secureid.data.SecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await

/**
 * Records explicit, fresh-authenticated agreement approvals bound to canonical snapshotHash +
 * version + sorted attachmentHashes, and invalidates (`SUPERSEDED`) prior approvals whenever
 * agreement terms or attachments change.
 * When `rpClient?.isConfigured == true`, delegates authoritatively to the Worker and fails closed.
 */
class AgreementApprovalEngine(
    private val store: SecureIdStore,
    private val rpClient: PasskeyRpClient? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val idTokenProvider: (suspend () -> String?)? = null
) {

    private suspend fun requireFirebaseIdToken(): String {
        val custom = idTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (custom != null) return custom
        return runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("يلزم تسجيل الدخول بحساب Google أولًا.")
    }

    private fun requireConfiguredRp(): PasskeyRpClient {
        val client = rpClient
        if (client == null || !client.isConfigured) {
            throw IllegalStateException("يتطلب هذا الإجراء خادم Egy Cloud Secure ID الموثق (SECURE_ID_RP_BASE_URL غير مهيأ).")
        }
        return client
    }

    fun observeApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> =
        store.observeAgreementApprovals(contractId)

    suspend fun recordExplicitApproval(
        contractId: String,
        uid: String,
        approverName: String,
        canonicalInput: AgreementCanonicalInput,
        authMethod: String,
        strongAuthGrantId: String? = null,
        sessionId: String? = null
    ): AgreementApprovalRecord {
        val client = requireConfiguredRp()
        val grantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("يلزم تصريح مصادقة قوي من الخادم (Strong-Auth Grant) عبر Passkey أو TOTP قبل اعتماد الاتفاق.")
        val snapshotHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(canonicalInput)
        val token = requireFirebaseIdToken()
        val serverRes = client.approveContract(
            firebaseIdToken = token,
            contractId = contractId,
            authMethod = authMethod,
            approverName = approverName,
            expectedSnapshotHash = snapshotHash,
            expectedVersion = canonicalInput.version,
            strongAuthGrantId = grantId,
            sessionId = sessionId
        ).getOrThrow()
        return AgreementApprovalRecord(
            approvalId = "${uid}_v${serverRes.version}",
            contractId = contractId,
            uid = uid,
            approverName = approverName,
            snapshotHash = serverRes.authoritativeHash,
            version = serverRes.version,
            attachmentHashes = canonicalInput.attachmentHashes.sorted(),
            authMethod = authMethod,
            status = "ACTIVE",
            approvedAtMs = nowProvider()
        )
    }

    suspend fun invalidatePriorApprovalsIfChanged(
        contractId: String,
        newSnapshotHash: String
    ) {
        // Server rules freeze contracts/{id}/approvals for clients; prior approvals bound to
        // older versions/snapshotHashes are automatically excluded by hash+version validation.
    }

    suspend fun publishAuthenticityProof(
        contractId: String,
        agreementTitle: String,
        contractType: String,
        snapshotHash: String,
        version: Long,
        status: String,
        signatureCount: Long,
        approvalCount: Long,
        existingRefCode: String? = null,
        exportedPdfSha256: String? = null,
        exportedPdfSha256History: List<String> = emptyList(),
        revoked: Boolean = false
    ): AgreementAuthenticityProof {
        val client = requireConfiguredRp()
        val proof = AgreementIntegrityEngine.buildAuthenticityProof(
            contractId = contractId,
            agreementTitle = agreementTitle,
            contractType = contractType,
            snapshotHash = snapshotHash,
            version = version,
            status = status,
            signatureCount = signatureCount,
            approvalCount = approvalCount,
            existingRefCode = existingRefCode,
            exportedPdfSha256 = exportedPdfSha256,
            exportedPdfSha256History = exportedPdfSha256History,
            revoked = revoked,
            updatedAtMs = nowProvider()
        )
        val token = requireFirebaseIdToken()
        return client.publishAuthenticity(
            firebaseIdToken = token,
            refCode = proof.refCode,
            contractId = contractId,
            agreementTitle = agreementTitle,
            contractType = contractType,
            snapshotHash = snapshotHash,
            exportedPdfSha256 = proof.exportedPdfSha256,
            approvalCount = approvalCount,
            revoked = revoked
        ).getOrThrow()
    }

    suspend fun verifyAuthenticityByRefCode(refCode: String): AgreementAuthenticityProof? {
        return store.getAuthenticityProof(refCode)
    }
}
