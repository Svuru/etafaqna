package com.egycloud.secureid.data

import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.PasskeyCredentialRecord
import com.egycloud.secureid.model.PrivacyConsentState
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrChallengeStatus
import com.egycloud.secureid.model.RecoveryCodeHashEntry
import com.egycloud.secureid.model.SecurityAuditEvent
import com.egycloud.secureid.model.SecuritySession
import com.egycloud.secureid.model.TotpConfig
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface SecureIdStore {
    fun observeCredentials(uid: String): Flow<List<PasskeyCredentialRecord>>
    suspend fun saveCredential(record: PasskeyCredentialRecord)
    suspend fun renameCredential(uid: String, credentialId: String, newLabel: String)
    suspend fun revokeCredential(uid: String, credentialId: String, revokedAtMs: Long)

    fun observeSessions(uid: String): Flow<List<SecuritySession>>
    suspend fun upsertSession(session: SecuritySession)
    suspend fun revokeSession(uid: String, sessionId: String, revokedAtMs: Long, reason: String)

    fun observeAuditEvents(uid: String): Flow<List<SecurityAuditEvent>>
    suspend fun appendAuditEvent(event: SecurityAuditEvent)
    suspend fun purgeOldAuditEvents(uid: String, olderThanMs: Long): Int

    fun observeRecoveryDocument(uid: String): Flow<RecoveryStateSnapshot>
    suspend fun saveTotpMetadata(uid: String, config: TotpConfig)
    suspend fun disableTotpMetadata(uid: String)
    suspend fun saveRecoveryCodeHashes(uid: String, entries: List<RecoveryCodeHashEntry>, generatedAtMs: Long)
    suspend fun markRecoveryCodeUsed(uid: String, codeId: String, usedAtMs: Long)

    suspend fun savePrivacyConsent(uid: String, consent: PrivacyConsentState)

    suspend fun createQrChallenge(challenge: QrChallenge)
    suspend fun getQrChallenge(challengeHash: String): QrChallenge?
    suspend fun consumeQrChallengeAtomic(
        challengeHash: String,
        consumerUid: String,
        expectedPurpose: QrChallengePurpose,
        nowMs: Long
    ): QrChallenge
    suspend fun revokeQrChallenge(challengeHash: String)

    suspend fun recordAgreementApproval(approval: AgreementApprovalRecord)
    fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>>
    suspend fun supersedeApprovalsForContract(contractId: String, currentSnapshotHash: String, supersededAtMs: Long)

    suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof)
    suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof?
}

data class RecoveryStateSnapshot(
    val totpEnabled: Boolean = false,
    val totpIssuer: String = "Egy Cloud Secure ID",
    val totpAccountLabel: String = "",
    val totpSecretFingerprint: String = "",
    val totpConfiguredAtMs: Long = 0L,
    val totpServerBacked: Boolean = false,
    val codeHashes: List<RecoveryCodeHashEntry> = emptyList(),
    val lastGeneratedAtMs: Long = 0L
)

class FirestoreSecureIdStore(
    private val db: FirebaseFirestore
) : SecureIdStore {

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun credentialsCol(uid: String) = userDoc(uid).collection("securityCredentials")
    private fun sessionsCol(uid: String) = userDoc(uid).collection("securitySessions")
    private fun legacyAuditCol(uid: String) = userDoc(uid).collection("securityAudit")
    private fun trustedAuditCol(uid: String) = userDoc(uid).collection("trustedSecurityAudit")
    private fun clientAuditCol(uid: String) = userDoc(uid).collection("clientSecurityEvents")
    private fun recoveryDoc(uid: String) = userDoc(uid).collection("recoveryState").document("config")
    private fun qrCol() = db.collection("qrChallenges")
    private fun approvalsCol(contractId: String) =
        db.collection("contracts").document(contractId).collection("approvals")
    private fun authenticityCol() = db.collection("agreementAuthenticity")

    override fun observeCredentials(uid: String): Flow<List<PasskeyCredentialRecord>> = callbackFlow {
        val reg = credentialsCol(uid)
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                val items = snap?.documents.orEmpty().map { doc ->
                    PasskeyCredentialRecord(
                        credentialId = doc.id,
                        uid = doc.getString("uid") ?: uid,
                        label = doc.getString("label").orEmpty(),
                        mode = doc.getString("mode").orEmpty(),
                        rpId = doc.getString("rpId").orEmpty(),
                        publicKeyFingerprint = doc.getString("publicKeyFingerprint").orEmpty(),
                        deviceName = doc.getString("deviceName").orEmpty(),
                        hardwareBacking = doc.getString("hardwareBacking") ?: "UNKNOWN",
                        active = doc.getBoolean("active") ?: true,
                        createdAtMs = doc.getLong("createdAtMs") ?: 0L,
                        lastUsedAtMs = doc.getLong("lastUsedAtMs") ?: 0L,
                        revokedAtMs = doc.getLong("revokedAtMs"),
                        securityEpoch = doc.getLong("securityEpoch") ?: 0L
                    )
                }
                trySend(items)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun saveCredential(record: PasskeyCredentialRecord) {
        val payload = hashMapOf<String, Any?>(
            "uid" to record.uid,
            "label" to record.label,
            "mode" to record.mode,
            "rpId" to record.rpId,
            "publicKeyFingerprint" to record.publicKeyFingerprint,
            "deviceName" to record.deviceName,
            "hardwareBacking" to record.hardwareBacking,
            "active" to record.active,
            "createdAtMs" to record.createdAtMs,
            "lastUsedAtMs" to record.lastUsedAtMs,
            "revokedAtMs" to record.revokedAtMs,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        credentialsCol(record.uid).document(record.credentialId).set(payload, SetOptions.merge()).await()
    }

    override suspend fun renameCredential(uid: String, credentialId: String, newLabel: String) {
        credentialsCol(uid).document(credentialId).update(
            mapOf(
                "label" to newLabel.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    override suspend fun revokeCredential(uid: String, credentialId: String, revokedAtMs: Long) {
        credentialsCol(uid).document(credentialId).update(
            mapOf(
                "active" to false,
                "revokedAtMs" to revokedAtMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    override fun observeSessions(uid: String): Flow<List<SecuritySession>> = callbackFlow {
        val reg = sessionsCol(uid)
            .orderBy("lastActiveAtMs", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                val items = snap?.documents.orEmpty().map { doc ->
                    SecuritySession(
                        sessionId = doc.id,
                        uid = doc.getString("uid") ?: uid,
                        deviceLabel = doc.getString("deviceLabel").orEmpty(),
                        platform = doc.getString("platform") ?: "Android",
                        authMethod = doc.getString("authMethod") ?: "GOOGLE_FIREBASE",
                        active = doc.getBoolean("active") ?: true,
                        createdAtMs = doc.getLong("createdAtMs") ?: 0L,
                        lastActiveAtMs = doc.getLong("lastActiveAtMs") ?: 0L,
                        lastFreshAuthAtMs = doc.getLong("lastFreshAuthAtMs") ?: 0L,
                        revokedAtMs = doc.getLong("revokedAtMs"),
                        revokedReason = doc.getString("revokedReason")
                    )
                }
                trySend(items)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun upsertSession(session: SecuritySession) {
        val payload = hashMapOf<String, Any?>(
            "uid" to session.uid,
            "deviceLabel" to session.deviceLabel,
            "platform" to session.platform,
            "authMethod" to session.authMethod,
            "active" to session.active,
            "createdAtMs" to session.createdAtMs,
            "lastActiveAtMs" to session.lastActiveAtMs,
            "lastFreshAuthAtMs" to session.lastFreshAuthAtMs,
            "revokedAtMs" to session.revokedAtMs,
            "revokedReason" to session.revokedReason,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        sessionsCol(session.uid).document(session.sessionId).set(payload, SetOptions.merge()).await()
    }

    override suspend fun revokeSession(uid: String, sessionId: String, revokedAtMs: Long, reason: String) {
        sessionsCol(uid).document(sessionId).update(
            mapOf(
                "active" to false,
                "revokedAtMs" to revokedAtMs,
                "revokedReason" to reason,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    override fun observeAuditEvents(uid: String): Flow<List<SecurityAuditEvent>> = callbackFlow {
        var latestTrusted: List<SecurityAuditEvent> = emptyList()
        var latestLegacy: List<SecurityAuditEvent> = emptyList()
        var latestClient: List<SecurityAuditEvent> = emptyList()

        fun emitMerged() {
            val combined = (latestTrusted + latestClient + latestLegacy)
                .sortedByDescending { it.createdAtMs }
                .take(80)
            trySend(combined)
        }

        fun mapDocs(
            docs: List<com.google.firebase.firestore.DocumentSnapshot>,
            defaultTrustSource: String,
            forceTrustSource: String? = null
        ): List<SecurityAuditEvent> = docs.map { doc ->
            SecurityAuditEvent(
                eventId = doc.id,
                uid = doc.getString("uid") ?: uid,
                eventType = doc.getString("eventType").orEmpty(),
                category = doc.getString("category").orEmpty(),
                titleAr = doc.getString("titleAr").orEmpty(),
                detailAr = doc.getString("detailAr").orEmpty(),
                severity = doc.getString("severity") ?: "INFO",
                trustSource = forceTrustSource ?: (doc.getString("trustSource") ?: defaultTrustSource),
                createdAtMs = doc.getLong("createdAtMs") ?: 0L
            )
        }

        val trustedReg = trustedAuditCol(uid)
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    latestTrusted = mapDocs(
                        snap.documents,
                        defaultTrustSource = AuditTrustSource.SERVER_TRUSTED,
                        forceTrustSource = AuditTrustSource.SERVER_TRUSTED
                    )
                    emitMerged()
                }
            }

        val clientReg = clientAuditCol(uid)
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    latestClient = mapDocs(
                        snap.documents,
                        defaultTrustSource = AuditTrustSource.CLIENT_REPORTED,
                        forceTrustSource = AuditTrustSource.CLIENT_REPORTED
                    )
                    emitMerged()
                }
            }

        val legacyReg = legacyAuditCol(uid)
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    latestLegacy = mapDocs(
                        snap.documents,
                        defaultTrustSource = AuditTrustSource.LEGACY_UNCLASSIFIED,
                        forceTrustSource = AuditTrustSource.LEGACY_UNCLASSIFIED
                    )
                    emitMerged()
                }
            }

        awaitClose {
            trustedReg.remove()
            clientReg.remove()
            legacyReg.remove()
        }
    }

    override suspend fun appendAuditEvent(event: SecurityAuditEvent) {
        val docRef = if (event.eventId.isNotBlank()) clientAuditCol(event.uid).document(event.eventId) else clientAuditCol(event.uid).document()
        val payload = hashMapOf<String, Any>(
            "uid" to event.uid,
            "eventType" to event.eventType,
            "category" to event.category,
            "titleAr" to event.titleAr,
            "detailAr" to event.detailAr,
            "severity" to event.severity,
            "trustSource" to AuditTrustSource.CLIENT_REPORTED,
            "createdAtMs" to event.createdAtMs
        )
        docRef.set(payload).await()
    }

    override suspend fun purgeOldAuditEvents(uid: String, olderThanMs: Long): Int {
        throw UnsupportedOperationException("SERVER_ONLY_AUDIT_RETENTION: سياسة الاحتفاظ وحذف سجلات التدقيق تُدار من الخادم فقط.")
    }

    @Suppress("UNCHECKED_CAST")
    override fun observeRecoveryDocument(uid: String): Flow<RecoveryStateSnapshot> = callbackFlow {
        val reg = recoveryDoc(uid).addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) {
                trySend(RecoveryStateSnapshot())
                return@addSnapshotListener
            }
            val rawCodes = snap.get("recoveryCodeHashes") as? List<Map<String, Any?>> ?: emptyList()
            val entries = rawCodes.map { m ->
                RecoveryCodeHashEntry(
                    codeId = m["codeId"] as? String ?: "",
                    salt = m["salt"] as? String ?: "",
                    hashHex = m["hashHex"] as? String ?: "",
                    used = m["used"] as? Boolean ?: false,
                    usedAtMs = (m["usedAtMs"] as? Number)?.toLong()
                )
            }
            trySend(
                RecoveryStateSnapshot(
                    totpEnabled = snap.getBoolean("totpEnabled") ?: false,
                    totpIssuer = snap.getString("totpIssuer") ?: "Egy Cloud Secure ID",
                    totpAccountLabel = snap.getString("totpAccountLabel").orEmpty(),
                    totpSecretFingerprint = snap.getString("totpSecretFingerprint").orEmpty(),
                    totpConfiguredAtMs = snap.getLong("totpConfiguredAtMs") ?: 0L,
                    totpServerBacked = snap.getBoolean("totpServerBacked") ?: false,
                    codeHashes = entries,
                    lastGeneratedAtMs = snap.getLong("lastGeneratedAtMs") ?: 0L
                )
            )
        }
        awaitClose { reg.remove() }
    }

    override suspend fun saveTotpMetadata(uid: String, config: TotpConfig) {
        throw IllegalStateException("SERVER_ONLY_RECOVERY_STATE: TOTP metadata can only be managed by the trusted Cloudflare Worker.")
    }

    override suspend fun disableTotpMetadata(uid: String) {
        throw IllegalStateException("SERVER_ONLY_RECOVERY_STATE: TOTP metadata can only be disabled by the trusted Cloudflare Worker.")
    }

    override suspend fun saveRecoveryCodeHashes(
        uid: String,
        entries: List<RecoveryCodeHashEntry>,
        generatedAtMs: Long
    ) {
        throw IllegalStateException("SERVER_ONLY_RECOVERY_STATE: Recovery codes can only be generated by the trusted Cloudflare Worker.")
    }

    override suspend fun markRecoveryCodeUsed(uid: String, codeId: String, usedAtMs: Long) {
        throw IllegalStateException("SERVER_ONLY_RECOVERY_STATE: Recovery codes can only be consumed by the trusted Cloudflare Worker.")
    }

    override suspend fun savePrivacyConsent(uid: String, consent: PrivacyConsentState) {
        userDoc(uid).set(
            mapOf(
                "privacyConsentAccepted" to consent.consentAccepted,
                "privacyConsentVersion" to consent.consentVersion,
                "privacyConsentAcceptedAtMs" to consent.acceptedAtMs,
                "securityAuditRetentionDays" to consent.retentionDays
            ),
            SetOptions.merge()
        ).await()
    }

    override suspend fun createQrChallenge(challenge: QrChallenge) {
        // Notice: challengeHash is doc ID and tokenForCreatorQrOnly is NEVER persisted to Firestore!
        val payload = hashMapOf<String, Any?>(
            "purpose" to challenge.purpose,
            "issuerUid" to challenge.issuerUid,
            "issuerDisplayName" to challenge.issuerDisplayName,
            "targetContractId" to challenge.targetContractId,
            "targetSessionId" to challenge.targetSessionId,
            "targetInviteCode" to challenge.targetInviteCode,
            "agreementSnapshotHash" to challenge.agreementSnapshotHash,
            "agreementVersion" to challenge.agreementVersion,
            "authenticityRefCode" to challenge.authenticityRefCode,
            "status" to QrChallengeStatus.ACTIVE.wireValue,
            "createdAtMs" to challenge.createdAtMs,
            "expiresAtMs" to challenge.expiresAtMs,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        qrCol().document(challenge.challengeHash).set(payload).await()
    }

    override suspend fun getQrChallenge(challengeHash: String): QrChallenge? {
        val doc = qrCol().document(challengeHash).get().await()
        if (!doc.exists()) return null
        return docToQrChallenge(doc.id, doc.data ?: emptyMap())
    }

    override suspend fun consumeQrChallengeAtomic(
        challengeHash: String,
        consumerUid: String,
        expectedPurpose: QrChallengePurpose,
        nowMs: Long
    ): QrChallenge {
        val ref = qrCol().document(challengeHash)
        return db.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) {
                throw IllegalStateException("QR_NOT_FOUND")
            }
            val current = docToQrChallenge(snap.id, snap.data ?: emptyMap())
            if (current.purpose != expectedPurpose.wireValue) {
                throw IllegalStateException("QR_PURPOSE_MISMATCH")
            }
            if (current.status == QrChallengeStatus.CONSUMED.wireValue) {
                throw IllegalStateException("QR_ALREADY_CONSUMED")
            }
            if (current.status == QrChallengeStatus.REVOKED.wireValue) {
                throw IllegalStateException("QR_REVOKED")
            }
            if (current.status != QrChallengeStatus.ACTIVE.wireValue || current.isExpiredAt(nowMs)) {
                throw IllegalStateException("QR_EXPIRED")
            }
            tx.update(
                ref,
                mapOf(
                    "status" to QrChallengeStatus.CONSUMED.wireValue,
                    "consumedAtMs" to nowMs,
                    "consumedByUid" to consumerUid
                )
            )
            current.copy(
                status = QrChallengeStatus.CONSUMED.wireValue,
                consumedAtMs = nowMs,
                consumedByUid = consumerUid
            )
        }.await()
    }

    override suspend fun revokeQrChallenge(challengeHash: String) {
        qrCol().document(challengeHash).update(
            mapOf("status" to QrChallengeStatus.REVOKED.wireValue)
        ).await()
    }

    override suspend fun recordAgreementApproval(approval: AgreementApprovalRecord) {
        val payload = hashMapOf<String, Any?>(
            "contractId" to approval.contractId,
            "uid" to approval.uid,
            "approverName" to approval.approverName,
            "snapshotHash" to approval.snapshotHash,
            "version" to approval.version,
            "attachmentHashes" to approval.attachmentHashes,
            "authMethod" to approval.authMethod,
            "status" to approval.status,
            "approvedAtMs" to approval.approvedAtMs,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        val docRef = if (approval.approvalId.isNotBlank()) {
            approvalsCol(approval.contractId).document(approval.approvalId)
        } else {
            approvalsCol(approval.contractId).document()
        }
        docRef.set(payload).await()
    }

    @Suppress("UNCHECKED_CAST")
    override fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> = callbackFlow {
        val reg = approvalsCol(contractId)
            .orderBy("approvedAtMs", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                val items = snap?.documents.orEmpty().map { doc ->
                    AgreementApprovalRecord(
                        approvalId = doc.id,
                        contractId = doc.getString("contractId") ?: contractId,
                        uid = doc.getString("uid").orEmpty(),
                        approverName = doc.getString("approverName").orEmpty(),
                        snapshotHash = doc.getString("snapshotHash").orEmpty(),
                        version = doc.getLong("version") ?: 1L,
                        attachmentHashes = (doc.get("attachmentHashes") as? List<String>).orEmpty(),
                        authMethod = doc.getString("authMethod").orEmpty(),
                        status = doc.getString("status") ?: "ACTIVE",
                        approvedAtMs = doc.getLong("approvedAtMs") ?: 0L,
                        supersededAtMs = doc.getLong("supersededAtMs")
                    )
                }
                trySend(items)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun supersedeApprovalsForContract(
        contractId: String,
        currentSnapshotHash: String,
        supersededAtMs: Long
    ) {
        val snap = approvalsCol(contractId)
            .whereEqualTo("status", "ACTIVE")
            .get()
            .await()
        val stale = snap.documents.filter { it.getString("snapshotHash") != currentSnapshotHash }
        if (stale.isEmpty()) return
        val batch = db.batch()
        stale.forEach { doc ->
            batch.update(
                doc.reference,
                mapOf(
                    "status" to "SUPERSEDED",
                    "supersededAtMs" to supersededAtMs
                )
            )
        }
        batch.commit().await()
    }

    override suspend fun upsertAuthenticityProof(proof: AgreementAuthenticityProof) {
        // Strictly NO PII fields stored in public authenticity registry!
        val existingDoc = runCatching { authenticityCol().document(proof.refCode).get().await() }.getOrNull()
        val existingHistory = (existingDoc?.get("exportedPdfSha256History") as? List<*>)
            ?.filterIsInstance<String>()
            .orEmpty()
        val existingSingle = existingDoc?.getString("exportedPdfSha256")
        val mergedHistory = (existingHistory + listOfNotNull(existingSingle) + proof.exportedPdfSha256History + listOfNotNull(proof.exportedPdfSha256))
            .map { it.trim().lowercase() }
            .filter { it.matches(Regex("^[a-f0-9]{64}$")) }
            .distinct()
            .takeLast(10)

        val payload = hashMapOf<String, Any?>(
            "contractId" to proof.contractId,
            "agreementTitle" to proof.agreementTitle,
            "contractType" to proof.contractType,
            "snapshotHash" to proof.snapshotHash,
            "exportedPdfSha256" to proof.exportedPdfSha256?.takeIf { it.isNotBlank() }?.lowercase(),
            "exportedPdfSha256History" to mergedHistory.takeIf { it.isNotEmpty() },
            "version" to proof.version,
            "status" to proof.status,
            "signatureCount" to proof.signatureCount,
            "approvalCount" to proof.approvalCount,
            "revoked" to proof.revoked,
            "updatedAtMs" to proof.updatedAtMs,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        authenticityCol().document(proof.refCode).set(payload, SetOptions.merge()).await()
    }

    override suspend fun getAuthenticityProof(refCode: String): AgreementAuthenticityProof? {
        val clean = refCode.trim().uppercase()
        if (clean.isBlank()) return null
        val doc = authenticityCol().document(clean).get().await()
        if (!doc.exists()) return null
        val history = (doc.get("exportedPdfSha256History") as? List<*>)
            ?.filterIsInstance<String>()
            ?.map { it.trim().lowercase() }
            ?.filter { it.matches(Regex("^[a-f0-9]{64}$")) }
            .orEmpty()
        return AgreementAuthenticityProof(
            refCode = doc.id,
            contractId = doc.getString("contractId").orEmpty(),
            agreementTitle = doc.getString("agreementTitle").orEmpty(),
            contractType = doc.getString("contractType").orEmpty(),
            snapshotHash = doc.getString("snapshotHash").orEmpty(),
            exportedPdfSha256 = doc.getString("exportedPdfSha256"),
            exportedPdfSha256History = history,
            version = doc.getLong("version") ?: 1L,
            status = doc.getString("status").orEmpty(),
            signatureCount = doc.getLong("signatureCount") ?: 0L,
            approvalCount = doc.getLong("approvalCount") ?: 0L,
            revoked = doc.getBoolean("revoked") ?: false,
            updatedAtMs = doc.getLong("updatedAtMs") ?: 0L
        )
    }

    private fun docToQrChallenge(docId: String, data: Map<String, Any?>): QrChallenge {
        return QrChallenge(
            challengeHash = docId,
            purpose = data["purpose"] as? String ?: "",
            issuerUid = data["issuerUid"] as? String ?: "",
            issuerDisplayName = data["issuerDisplayName"] as? String ?: "",
            targetContractId = data["targetContractId"] as? String,
            targetSessionId = data["targetSessionId"] as? String,
            targetInviteCode = data["targetInviteCode"] as? String,
            agreementSnapshotHash = data["agreementSnapshotHash"] as? String,
            agreementVersion = (data["agreementVersion"] as? Number)?.toLong(),
            authenticityRefCode = data["authenticityRefCode"] as? String,
            status = data["status"] as? String ?: QrChallengeStatus.ACTIVE.wireValue,
            createdAtMs = (data["createdAtMs"] as? Number)?.toLong() ?: 0L,
            expiresAtMs = (data["expiresAtMs"] as? Number)?.toLong() ?: 0L,
            consumedAtMs = (data["consumedAtMs"] as? Number)?.toLong(),
            consumedByUid = data["consumedByUid"] as? String
        )
    }
}
