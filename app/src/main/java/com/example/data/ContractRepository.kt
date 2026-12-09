package com.example.data

import android.content.Context
import com.egycloud.secureid.agreement.AgreementApprovalEngine
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.data.FirestoreSecureIdStore
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.IdDocumentType
import com.egycloud.secureid.model.IdentityReviewStatus
import com.egycloud.secureid.passkey.PasskeyRpClient
import com.egycloud.secureid.session.SessionSecurityManager
import com.example.R
import com.example.util.AgreementFormatters
import com.example.util.CryptoAndPdfUtils
import com.example.data.local.OfflineCacheRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class FormalContractBundle(
    val contract: ContractRecord,
    val signatures: List<ContractSignature>,
    val attachments: List<ContractAttachment>,
    val auditLogs: List<ContractAuditLog>,
    val sharedSpace: SharedSpace? = null
)

private sealed interface RemoteSyncState<out T> {
    data object Pending : RemoteSyncState<Nothing>
    data class Data<T>(val value: T) : RemoteSyncState<T>
    data object Failed : RemoteSyncState<Nothing>
}

class ContractRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val localCache: OfflineCacheRepository? = null,
    private val rpClient: PasskeyRpClient? = null,
    private val sessionSecurityManager: SessionSecurityManager? = null
) {
    private val approvalEngine: AgreementApprovalEngine by lazy {
        AgreementApprovalEngine(
            store = FirestoreSecureIdStore(db),
            rpClient = rpClient
        )
    }

    private fun requireConfiguredRpClient(): PasskeyRpClient {
        val client = rpClient
        if (client == null || !client.isConfigured) {
            throw IllegalStateException("يتطلب هذا الإجراء الحساس خادم Egy Cloud Secure ID الموثق (SECURE_ID_RP_BASE_URL غير مهيأ).")
        }
        return client
    }

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUser(): FirebaseUser {
        return auth.currentUser
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun requireUserId(): String = requireUser().uid

    private suspend fun requireIdToken(): String {
        val user = requireUser()
        return user.getIdToken(false).await()?.token?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("تعذر الحصول على رمز مصادقة Firebase.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeAgreementApprovals(contractId: String): Flow<List<AgreementApprovalRecord>> {
        return approvalEngine.observeApprovals(contractId)
            .catch { emit(emptyList()) }
    }

    suspend fun recordExplicitAgreementApproval(
        contract: ContractRecord,
        authMethod: String,
        strongAuthGrantId: String? = null
    ): Result<AgreementApprovalRecord> {
        val path = "contracts/${contract.id}/approvals"
        return try {
            requireConfiguredRpClient()
            val grantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: sessionSecurityManager?.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "CONTRACT_APPROVE",
                    expectedTargetId = contract.id,
                    expectedContractVersion = contract.effectiveVersion,
                    expectedSnapshotHash = contract.snapshotHash,
                    allowRecoveryCode = false
                )?.grantId
                ?: throw IllegalStateException("يلزم تصريح مصادقة قوي من الخادم (Passkey أو TOTP) لاعتماد هذا الاتفاق.")
            val user = requireUser()
            val uid = user.uid
            check(uid in contract.memberUids) { "ليست لديك صلاحية الموافقة على هذا العقد." }
            val approverName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val canonicalInput = AgreementCanonicalInput(
                contractType = contract.contractType,
                title = contract.title,
                terms = contract.terms,
                amount = contract.amount,
                currency = contract.currency,
                dueDate = contract.dueDate,
                version = contract.effectiveVersion,
                attachmentHashes = contract.attachmentHashes
            )
            val record = approvalEngine.recordExplicitApproval(
                contractId = contract.id,
                uid = uid,
                approverName = approverName,
                canonicalInput = canonicalInput,
                authMethod = authMethod,
                strongAuthGrantId = grantId,
                sessionId = sessionSecurityManager?.currentSessionId
            )
            Result.success(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun verifyAuthenticityByRefCode(refCode: String): Result<AgreementAuthenticityProof?> = runCatching {
        approvalEngine.verifyAuthenticityByRefCode(refCode)
    }

    suspend fun recordExportedPdfHash(
        contract: ContractRecord,
        exportedPdfSha256: String
    ): Result<Unit> = runCatching {
        requireConfiguredRpClient()
        val uid = requireUserId()
        check(uid in contract.memberUids) { "غير مصرح بتحديث بصمة الوثيقة." }
        val cleanHash = exportedPdfSha256.trim().lowercase()
        require(cleanHash.matches(Regex("^[a-f0-9]{64}$"))) { "Invalid PDF SHA-256" }
        val activeApprovals = approvalEngine.observeApprovals(contract.id).first()
            .count { it.status == "ACTIVE" && it.snapshotHash == contract.snapshotHash }
            .toLong()
        approvalEngine.publishAuthenticityProof(
            contractId = contract.id,
            agreementTitle = contract.title,
            contractType = contract.contractType,
            snapshotHash = contract.snapshotHash,
            version = contract.effectiveVersion,
            status = contract.status,
            signatureCount = contract.signatureCount,
            approvalCount = activeApprovals,
            existingRefCode = contract.authenticityRefCode,
            exportedPdfSha256 = cleanHash
        )
    }.map { }

    private fun <T> withOfflineListCache(
        remoteFlow: Flow<List<T>>,
        cacheFlow: Flow<List<T>>?
    ): Flow<List<T>> {
        if (cacheFlow == null) return remoteFlow
        val wrappedRemote: Flow<RemoteSyncState<List<T>>> = remoteFlow
            .map<List<T>, RemoteSyncState<List<T>>> { RemoteSyncState.Data(it) }
            .onStart { emit(RemoteSyncState.Pending) }
            .catch { emit(RemoteSyncState.Failed) }
        return combine(cacheFlow, wrappedRemote) { cached, remote ->
            when (remote) {
                is RemoteSyncState.Data -> remote.value
                RemoteSyncState.Failed -> cached
                RemoteSyncState.Pending -> if (cached.isNotEmpty()) cached else null
            }
        }.filterNotNull()
    }

    private fun <T> withOfflineItemCache(
        remoteFlow: Flow<T?>,
        cacheFlow: Flow<T?>?
    ): Flow<T?> {
        if (cacheFlow == null) return remoteFlow
        val wrappedRemote: Flow<RemoteSyncState<T?>> = remoteFlow
            .map<T?, RemoteSyncState<T?>> { RemoteSyncState.Data(it) }
            .onStart { emit(RemoteSyncState.Pending) }
            .catch { emit(RemoteSyncState.Failed) }
        return combine(cacheFlow, wrappedRemote) { cached, remote ->
            when (remote) {
                is RemoteSyncState.Data -> remote.value
                RemoteSyncState.Failed -> cached
                RemoteSyncState.Pending -> cached
            }
        }
    }

    fun observeAllCachedSpaceDocuments(userId: String): Flow<List<SpaceDocument>> {
        return localCache?.observeAllUserSpaceDocuments(userId) ?: flowOf(emptyList())
    }

    fun observeAllCachedContractAttachments(userId: String): Flow<List<Pair<String, ContractAttachment>>> {
        return localCache?.observeAllUserContractAttachments(userId) ?: flowOf(emptyList())
    }

    suspend fun updateCachedSpaceDocOcr(docId: String, text: String) {
        localCache?.updateSpaceDocumentOcrText(docId, text)
    }

    suspend fun updateCachedAttachmentOcr(attachmentId: String, text: String) {
        localCache?.updateContractAttachmentOcrText(attachmentId, text)
    }

    fun observeSpaces(userId: String): Flow<List<SharedSpace>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces"
        val remoteFlow = db.collection("spaces")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                val list = snapshot.toObjects(SharedSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                localCache?.cacheSpaces(list)
                list
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.LIST, path, uid)
                if (localCache == null) throw error
                throw error
            }
        emitAll(withOfflineListCache(remoteFlow, localCache?.observeSpaces(uid)))
    }

    fun observeSpace(spaceId: String): Flow<SharedSpace?> = flow {
        val uid = requireUserId()
        val path = "spaces/$spaceId"
        val remoteFlow = db.collection("spaces").document(spaceId)
            .snapshots()
            .map { snap ->
                val item = if (snap.exists()) {
                    snap.toObject(SharedSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
                if (item != null) localCache?.cacheSpace(item)
                item
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.GET, path, uid)
                throw error
            }
        emitAll(withOfflineItemCache(remoteFlow, localCache?.observeSpace(spaceId)))
    }

    fun observeSpaceDocuments(spaceId: String, userId: String): Flow<List<SpaceDocument>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces/$spaceId/documents"
        val remoteFlow = db.collection("spaces").document(spaceId).collection("documents")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                val list = snapshot.toObjects(SpaceDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                localCache?.cacheSpaceDocuments(spaceId, list)
                list
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.LIST, path, uid)
                throw error
            }
        emitAll(withOfflineListCache(remoteFlow, localCache?.observeSpaceDocuments(spaceId, uid)))
    }

    fun observeSpacePaymentMemos(spaceId: String, userId: String): Flow<List<PaymentMemo>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces/$spaceId/paymentMemos"
        val remoteFlow = db.collection("spaces").document(spaceId).collection("paymentMemos")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                val list = snapshot.toObjects(PaymentMemo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(
                        compareBy<PaymentMemo> { it.statusEnum == PaymentMemoStatus.PAID }
                            .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                    )
                localCache?.cachePaymentMemos(list)
                list
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.LIST, path, uid)
                throw error
            }
        emitAll(withOfflineListCache(remoteFlow, localCache?.observePaymentMemos(spaceId, uid)))
    }

    fun observeSpacePaymentReminders(spaceId: String, userId: String): Flow<List<SpacePaymentReminder>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces/$spaceId/paymentReminders"
        emitAll(
            db.collection("spaces").document(spaceId).collection("paymentReminders")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SpacePaymentReminder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSpaceActivityLogs(spaceId: String, userId: String): Flow<List<SpaceActivityLog>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces/$spaceId/activityLogs"
        emitAll(
            db.collection("spaces").document(spaceId).collection("activityLogs")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SpaceActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSpaceDocumentAnnotations(spaceId: String, userId: String): Flow<List<SpaceDocumentAnnotation>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces/$spaceId/documentAnnotations"
        emitAll(
            db.collection("spaces").document(spaceId).collection("documentAnnotations")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SpaceDocumentAnnotation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAllMyPaymentReminders(userId: String, spaceIds: List<String>): Flow<List<SpacePaymentReminder>> {
        val cleanIds = spaceIds.distinct().filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return flowOf(emptyList())
        val perSpaceFlows = cleanIds.map { spaceId ->
            observeSpacePaymentReminders(spaceId, userId).catch { emit(emptyList()) }
        }
        return combine(perSpaceFlows) { lists ->
            lists.flatMap { it }
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }
    }

    fun observeAllMyPendingPaymentMemos(userId: String, spaceIds: List<String>): Flow<List<PaymentMemo>> {
        val cleanIds = spaceIds.distinct().filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return flowOf(emptyList())
        val perSpaceFlows = cleanIds.map { spaceId ->
            observeSpacePaymentMemos(spaceId, userId)
                .map { list -> list.filter { it.statusEnum == PaymentMemoStatus.PENDING } }
                .catch { emit(emptyList()) }
        }
        return combine(perSpaceFlows) { lists ->
            lists.flatMap { it }.distinctBy { "${it.spaceId}_${it.id}" }
        }
    }

    fun observeIncomingInvites(userId: String): Flow<List<InviteLookup>> = flow {
        val user = requireUser()
        val uid = user.uid
        require(uid == userId) { "Signed-in user mismatch" }
        val email = user.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val authPhone = user.phoneNumber?.trim()?.takeIf { it.isNotBlank() }

        val flows = mutableListOf<Flow<List<InviteLookup>>>()
        if (email != null) {
            flows += db.collection("invites")
                .whereEqualTo("invitedContact", email)
                .snapshots()
                .map { snap ->
                    snap.toObjects(InviteLookup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        }
        val profileDoc = runCatching { db.collection("users").document(uid).get().await() }.getOrNull()
        val whatsappPhone = profileDoc?.getString("whatsappPhoneNumber")
            ?.takeIf { profileDoc.getBoolean("whatsappVerified") == true && it.isNotBlank() }
        val legacyPhone = profileDoc?.getString("phoneNumber")
            ?.takeIf { profileDoc.getBoolean("phoneVerified") == true && it.isNotBlank() }
        val distinctPhones = listOfNotNull(whatsappPhone, legacyPhone, authPhone).distinct()
        distinctPhones.forEach { phone ->
            flows += db.collection("invites")
                .whereEqualTo("invitedContact", phone)
                .snapshots()
                .map { snap ->
                    snap.toObjects(InviteLookup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { emit(emptyList()) }
        }

        if (flows.isEmpty()) {
            emit(emptyList())
        } else {
            emitAll(
                combine(flows) { arrays ->
                    arrays.flatMap { it }
                        .distinctBy { it.inviteCode }
                        .filter { it.status == "OPEN" && it.creatorId != uid }
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
            )
        }
    }

    fun observeContracts(userId: String): Flow<List<ContractRecord>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "contracts"
        val remoteFlow = db.collection("contracts")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                val list = snapshot.toObjects(ContractRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                localCache?.cacheContracts(list)
                list
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.LIST, path, uid)
                throw error
            }
        emitAll(withOfflineListCache(remoteFlow, localCache?.observeContracts(uid)))
    }

    fun observeContract(contractId: String): Flow<ContractRecord?> = flow {
        val uid = requireUserId()
        val path = "contracts/$contractId"
        val remoteFlow = db.collection("contracts").document(contractId)
            .snapshots()
            .map { snap ->
                val item = if (snap.exists()) {
                    snap.toObject(ContractRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
                if (item != null) localCache?.cacheContract(item)
                item
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.GET, path, uid)
                throw error
            }
        emitAll(withOfflineItemCache(remoteFlow, localCache?.observeContract(contractId)))
    }

    fun observeSignatures(contractId: String, userId: String): Flow<List<ContractSignature>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "contracts/$contractId/signatures"
        emitAll(
            db.collection("contracts").document(contractId).collection("signatures")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContractSignature::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAttachments(contractId: String, userId: String): Flow<List<ContractAttachment>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "contracts/$contractId/attachments"
        val remoteFlow = db.collection("contracts").document(contractId).collection("attachments")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                val list = snapshot.toObjects(ContractAttachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                localCache?.cacheContractAttachments(contractId, list)
                list
            }
            .catch { error ->
                unwrapAndLog(error, OperationType.LIST, path, uid)
                throw error
            }
        emitAll(withOfflineListCache(remoteFlow, localCache?.observeContractAttachments(contractId, uid)))
    }

    fun observeAuditLogs(contractId: String, userId: String): Flow<List<ContractAuditLog>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val contractRef = db.collection("contracts").document(contractId)

        fun observeTaggedLogs(collectionName: String, trustSource: String, filterByMemberUids: Boolean): Flow<List<ContractAuditLog>> {
            val path = "contracts/$contractId/$collectionName"
            val query = if (filterByMemberUids) {
                contractRef.collection(collectionName).whereArrayContains("memberUids", uid)
            } else {
                contractRef.collection(collectionName)
            }
            return query
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContractAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.copy(trustSource = trustSource) }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    emit(emptyList())
                }
                .onStart { emit(emptyList()) }
        }

        emitAll(
            combine(
                observeTaggedLogs("trustedAuditLogs", AuditTrustSource.SERVER_TRUSTED, filterByMemberUids = false),
                observeTaggedLogs("clientActivityLogs", AuditTrustSource.CLIENT_REPORTED, filterByMemberUids = false),
                observeTaggedLogs("auditLogs", AuditTrustSource.LEGACY_UNCLASSIFIED, filterByMemberUids = true)
            ) { trusted, client, legacy ->
                (trusted + client + legacy)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
        )
    }

    private fun unwrapAndLog(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            val safeName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "مستخدم اتفقنا").take(80)
            val safeEmail = (user.email ?: "user@etafaqna.app").take(120)
            if (!snap.exists()) {
                // Server-managed phone/WhatsApp verification fields are intentionally omitted on client create.
                val payload = mapOf(
                    "userId" to user.uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "verificationStatus" to "unverified",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveVerificationProof(
        proofHash: String,
        status: IdentityReviewStatus = IdentityReviewStatus.VERIFIED_ID_SELFIE,
        docType: IdDocumentType? = null,
        documentDigest: String? = null,
        reviewNote: String? = null,
        isExpired: Boolean = false,
        qualityAcceptable: Boolean = true,
        faceSelfieChecked: Boolean = true,
        maskedNumber: String? = null
    ): Result<Unit> {
        var path = "users"
        return try {
            val client = requireConfiguredRpClient()
            val uid = requireUserId()
            path = "users/$uid"
            val idToken = requireIdToken()
            val digest = documentDigest?.takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }
                ?: CryptoAndPdfUtils.sha256Hex("id_fallback|$uid|$proofHash")
            client.submitIdentityStatus(
                firebaseIdToken = idToken,
                docType = (docType ?: IdDocumentType.EGYPT_NATIONAL_ID).wireValue,
                documentDigest = digest,
                proofHash = proofHash.lowercase(),
                isExpired = isExpired,
                qualityAcceptable = qualityAcceptable,
                faceSelfieChecked = faceSelfieChecked,
                maskedNumber = maskedNumber,
                reviewNote = reviewNote
            ).getOrThrow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearVerificationProof(): Result<Unit> {
        var path = "users"
        return try {
            val client = requireConfiguredRpClient()
            val uid = requireUserId()
            path = "users/$uid"
            val idToken = requireIdToken()
            client.clearIdentityStatus(idToken).getOrThrow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createContract(
        contractType: ContractType,
        title: String,
        invitedPartyName: String,
        invitedPartyContact: String,
        terms: String,
        amount: Double?,
        currency: String,
        dueDate: String?,
        sendForApproval: Boolean,
        requireFreshApproval: Boolean = false,
        spaceId: String? = null,
        partnerUid: String? = null,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ): Result<String> {
        var path = "contracts"
        return try {
            val user = requireUser()
            val uid = user.uid
            val creatorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "مستخدم").take(80)
            val creatorEmail = (user.email ?: "user@etafaqna.app").take(120)

            val docRef = db.collection("contracts").document()
            val contractId = docRef.id
            path = docRef.path
            val inviteCode = CryptoAndPdfUtils.generateInviteCode()
            val shareLink = AgreementFormatters.buildSecureInviteLink(inviteCode)
            val cleanTitle = title.trim().take(120)
            val cleanTerms = terms.trim().take(3000)
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanParty = invitedPartyName.trim().takeIf { it.isNotEmpty() }?.take(80)
            val (normalizedContact, channel) = AgreementFormatters.normalizeContactAndChannel(invitedPartyContact)
            val cleanContact = normalizedContact.takeIf { it.isNotEmpty() }
            val cleanCurrency = currency.trim().ifBlank { "جنيه" }.take(16)
            val cleanSpaceId = spaceId?.trim()?.takeIf { it.isNotBlank() }
            val cleanPartnerUid = partnerUid?.trim()?.takeIf { it.isNotBlank() && it != uid }
            val memberUids = if (cleanSpaceId != null && cleanPartnerUid != null) {
                listOf(uid, cleanPartnerUid).sorted()
            } else {
                listOf(uid)
            }
            val status = if (sendForApproval || memberUids.size > 1) {
                ContractStatus.PENDING_APPROVALS.name
            } else {
                ContractStatus.DRAFT.name
            }
            val resolvedCategory = category ?: DocumentTagHelper.suggestCategory(
                title = cleanTitle,
                extractedText = cleanTerms,
                contractType = contractType
            )
            val cleanTags = DocumentTagHelper.normalizeTags(tags)
            val version = 1L
            val snapshotHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(
                AgreementCanonicalInput(
                    contractType = contractType.name,
                    title = cleanTitle,
                    terms = cleanTerms,
                    amount = amount,
                    currency = cleanCurrency,
                    dueDate = cleanDue,
                    version = version,
                    attachmentHashes = emptyList()
                )
            )
            val refCode = AgreementIntegrityEngine.generateAuthenticityRefCode(contractId, snapshotHash)

            val contractPayload = mapOf(
                "creatorId" to uid,
                "creatorName" to creatorName,
                "creatorEmail" to creatorEmail,
                "memberUids" to memberUids,
                "spaceId" to cleanSpaceId,
                "inviteCode" to inviteCode,
                "invitedPartyName" to cleanParty,
                "invitedPartyContact" to cleanContact,
                "requirePhoneVerification" to false,
                "requireFreshApproval" to requireFreshApproval,
                "contractType" to contractType.name,
                "title" to cleanTitle,
                "terms" to cleanTerms,
                "amount" to amount,
                "currency" to cleanCurrency,
                "dueDate" to cleanDue,
                "status" to status,
                "snapshotHash" to snapshotHash,
                "version" to version,
                "attachmentHashes" to emptyList<String>(),
                "authenticityRefCode" to refCode,
                "attachmentCount" to 0L,
                "signatureCount" to 0L,
                "category" to resolvedCategory.name,
                "tags" to cleanTags,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(contractPayload).await()
            runCatching {
                approvalEngine.publishAuthenticityProof(
                    contractId = contractId,
                    agreementTitle = cleanTitle,
                    contractType = contractType.name,
                    snapshotHash = snapshotHash,
                    version = version,
                    status = status,
                    signatureCount = 0L,
                    approvalCount = 0L,
                    existingRefCode = refCode
                )
            }

            val invitePayload = mapOf(
                "contractId" to contractId,
                "creatorId" to uid,
                "creatorName" to creatorName,
                "contractTitle" to cleanTitle,
                "contractType" to contractType.name,
                "invitedName" to cleanParty,
                "invitedContact" to cleanContact,
                "inviteChannel" to channel,
                "shareLink" to shareLink,
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            db.collection("invites").document(inviteCode).set(invitePayload).await()

            if (cleanSpaceId != null) {
                runCatching {
                    db.collection("spaces").document(cleanSpaceId).update(
                        mapOf(
                            "lastContractTitle" to cleanTitle,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                if (memberUids.size == 2) {
                    recordSpaceActivity(
                        spaceId = cleanSpaceId,
                        memberUids = memberUids,
                        eventType = SpaceActivityEventType.CONTRACT_CREATED,
                        summary = "تم إنشاء عقد جديد في المساحة: $cleanTitle (${contractType.displayLabel})",
                        targetId = contractId,
                        targetTitle = cleanTitle
                    )
                }
            }

            appendAuditLog(
                contractId = contractId,
                memberUids = memberUids,
                action = "CREATED",
                summary = "تم إنشاء ${contractType.displayLabel} بحالة ${ContractStatus.fromRaw(status).displayLabel}",
                snapshotHash = snapshotHash
            )

            Result.success(contractId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendContractInvite(
        contract: ContractRecord,
        invitedName: String,
        invitedContactRaw: String
    ): Result<InviteLookup> {
        val path = "invites/${contract.inviteCode}"
        return try {
            val uid = requireUserId()
            check(contract.creatorId == uid) { "منشئ العقد فقط يمكنه تحديث بيانات الدعوة." }
            val cleanName = invitedName.trim().take(80)
            val (normalizedContact, channel) = AgreementFormatters.normalizeContactAndChannel(invitedContactRaw)
            val shareLink = AgreementFormatters.buildSecureInviteLink(contract.inviteCode)

            val inviteRef = db.collection("invites").document(contract.inviteCode)
            val inviteSnap = inviteRef.get().await()
            if (inviteSnap.exists()) {
                val inviteUpdates = mutableMapOf<String, Any>(
                    "status" to "OPEN",
                    "contractTitle" to contract.title.take(120),
                    "inviteChannel" to channel,
                    "shareLink" to shareLink
                )
                if (cleanName.isNotEmpty()) inviteUpdates["invitedName"] = cleanName
                if (normalizedContact.isNotEmpty()) inviteUpdates["invitedContact"] = normalizedContact
                inviteRef.update(inviteUpdates).await()
            } else {
                val payload = mapOf(
                    "contractId" to contract.id,
                    "creatorId" to uid,
                    "creatorName" to contract.creatorName.ifBlank { "مستخدم" }.take(80),
                    "contractTitle" to contract.title.take(120),
                    "contractType" to contract.contractType,
                    "invitedName" to cleanName.takeIf { it.isNotEmpty() },
                    "invitedContact" to normalizedContact.takeIf { it.isNotEmpty() },
                    "inviteChannel" to channel,
                    "shareLink" to shareLink,
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                inviteRef.set(payload).await()
            }

            if (contract.memberUids.size < 2 && contract.statusEnum != ContractStatus.COMPLETED) {
                val contractUpdates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanName.isNotEmpty()) contractUpdates["invitedPartyName"] = cleanName
                if (normalizedContact.isNotEmpty()) contractUpdates["invitedPartyContact"] = normalizedContact
                if (contractUpdates.size > 1) {
                    db.collection("contracts").document(contract.id).update(contractUpdates).await()
                }
            }

            Result.success(
                InviteLookup(
                    inviteCode = contract.inviteCode,
                    contractId = contract.id,
                    creatorId = contract.creatorId,
                    creatorName = contract.creatorName,
                    contractTitle = contract.title,
                    contractType = contract.contractType,
                    invitedName = cleanName,
                    invitedContact = normalizedContact,
                    inviteChannel = channel,
                    shareLink = shareLink,
                    status = "OPEN"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDraftContract(
        existing: ContractRecord,
        contractType: ContractType,
        title: String,
        invitedPartyName: String,
        invitedPartyContact: String,
        terms: String,
        amount: Double?,
        currency: String,
        dueDate: String?,
        sendForApproval: Boolean,
        requireFreshApproval: Boolean = existing.requireFreshApproval,
        category: DocumentCategory? = null,
        tags: List<String> = existing.tags
    ): Result<Unit> {
        val path = "contracts/${existing.id}"
        return try {
            val uid = requireUserId()
            check(existing.creatorId == uid) { "Only creator can edit draft terms" }
            check(!existing.statusEnum.isLockedForEdits) {
                "Signed or completed contracts cannot be modified; create a separate amendment instead"
            }

            val cleanTitle = title.trim().take(120)
            val cleanTerms = terms.trim().take(3000)
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanParty = invitedPartyName.trim().take(80)
            val (normalizedContact, channel) = AgreementFormatters.normalizeContactAndChannel(invitedPartyContact)
            val cleanCurrency = currency.trim().ifBlank { "جنيه" }.take(16)
            val status = if (sendForApproval) ContractStatus.PENDING_APPROVALS.name else ContractStatus.DRAFT.name
            val resolvedCategory = category ?: DocumentCategory.fromRaw(existing.category)
                ?: DocumentCategory.fromContractType(contractType)
            val cleanTags = DocumentTagHelper.normalizeTags(tags)
            val nextVersion = existing.effectiveVersion + 1L
            val snapshotHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(
                AgreementCanonicalInput(
                    contractType = contractType.name,
                    title = cleanTitle,
                    terms = cleanTerms,
                    amount = amount,
                    currency = cleanCurrency,
                    dueDate = cleanDue,
                    version = nextVersion,
                    attachmentHashes = existing.attachmentHashes
                )
            )
            val refCode = existing.authenticityRefCode?.takeIf { it.isNotBlank() }
                ?: AgreementIntegrityEngine.generateAuthenticityRefCode(existing.id, snapshotHash)

            val updates = mutableMapOf<String, Any>(
                "invitedPartyName" to cleanParty,
                "invitedPartyContact" to normalizedContact,
                "requirePhoneVerification" to false,
                "requireFreshApproval" to requireFreshApproval,
                "contractType" to contractType.name,
                "title" to cleanTitle,
                "terms" to cleanTerms,
                "currency" to cleanCurrency,
                "status" to status,
                "snapshotHash" to snapshotHash,
                "version" to nextVersion,
                "signatureCount" to 0L,
                "authenticityRefCode" to refCode,
                "category" to resolvedCategory.name,
                "tags" to cleanTags,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (amount != null) updates["amount"] = amount else updates["amount"] = FieldValue.delete()
            if (cleanDue != null) updates["dueDate"] = cleanDue else updates["dueDate"] = FieldValue.delete()

            db.collection("contracts").document(existing.id).update(updates).await()
            runCatching {
                approvalEngine.invalidatePriorApprovalsIfChanged(existing.id, snapshotHash)
                approvalEngine.publishAuthenticityProof(
                    contractId = existing.id,
                    agreementTitle = cleanTitle,
                    contractType = contractType.name,
                    snapshotHash = snapshotHash,
                    version = nextVersion,
                    status = status,
                    signatureCount = 0L,
                    approvalCount = 0L,
                    existingRefCode = refCode
                )
                appendAuditLog(
                    contractId = existing.id,
                    memberUids = existing.memberUids,
                    action = "REVISED",
                    summary = if (existing.signatureCount > 0L) {
                        "تعديل البنود قبل الاكتمال إلى v$nextVersion (حُفظت توقيعات v${existing.effectiveVersion} كأرشيف تاريخي ويلزم إعادة الاعتماد والتوقيع)"
                    } else {
                        "تحديث بنود العقد إلى الإصدار v$nextVersion"
                    },
                    snapshotHash = snapshotHash
                )
            }
            if (existing.inviteCode.isNotBlank()) {
                db.collection("invites").document(existing.inviteCode).update(
                    mapOf(
                        "contractTitle" to cleanTitle,
                        "invitedName" to cleanParty,
                        "invitedContact" to normalizedContact,
                        "inviteChannel" to channel,
                        "shareLink" to AgreementFormatters.buildSecureInviteLink(existing.inviteCode),
                        "status" to "OPEN"
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Creates a separate amendment agreement derived from a locked SIGNED or COMPLETED contract.
     * The original signed contract and all its historical signatures remain completely intact.
     */
    suspend fun createSignedContractAmendment(
        original: ContractRecord,
        newTitle: String,
        newTerms: String,
        newAmount: Double? = original.amount,
        newDueDate: String? = original.dueDate
    ): Result<String> {
        val path = "contracts"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(uid in original.memberUids) { "ليست لديك صلاحية إنشاء ملحق لهذا العقد." }
            check(original.statusEnum.isLockedForEdits) {
                "العقد غير مكتمل التوقيع بعد — يمكنك تعديله مباشرة قبل اكتمال التوقيعات."
            }

            val refNote = buildString {
                append("[ملحق / إصدار جديد من عقد موقع — الأصل: ")
                append(original.title.take(60))
                original.authenticityRefCode?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                append(" · v${original.effectiveVersion}]")
            }
            val combinedTerms = buildString {
                append(refNote)
                append("\n\n")
                append(newTerms.trim().ifBlank { original.terms })
            }.take(3000)

            val docRef = db.collection("contracts").document()
            val contractId = docRef.id
            val creatorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "مستخدم").take(80)
            val creatorEmail = (user.email ?: "").take(120)
            val cleanTitle = newTitle.trim().ifBlank { "ملحق: ${original.title}" }.take(120)
            val cleanParty = original.invitedPartyName.take(80)
            val cleanContact = original.invitedPartyContact.take(120)
            val cleanCurrency = original.currency.ifBlank { "جنيه" }.take(16)
            val cleanDue = newDueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val inviteCode = CryptoAndPdfUtils.generateInviteCode()
            val version = 1L
            val memberUids = original.memberUids.distinct().take(2).ifEmpty { listOf(uid) }
            val status = if (memberUids.size >= 2) ContractStatus.PENDING_APPROVALS.name else ContractStatus.DRAFT.name
            val snapshotHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(
                AgreementCanonicalInput(
                    contractType = original.contractType,
                    title = cleanTitle,
                    terms = combinedTerms,
                    amount = newAmount,
                    currency = cleanCurrency,
                    dueDate = cleanDue,
                    version = version,
                    attachmentHashes = emptyList()
                )
            )
            val refCode = AgreementIntegrityEngine.generateAuthenticityRefCode(contractId, snapshotHash)
            val cleanSpaceId = original.spaceId?.trim()?.takeIf { it.isNotEmpty() }

            val payload = mapOf(
                "creatorId" to uid,
                "creatorName" to creatorName,
                "creatorEmail" to creatorEmail,
                "memberUids" to memberUids,
                "spaceId" to cleanSpaceId,
                "inviteCode" to inviteCode,
                "invitedPartyName" to cleanParty,
                "invitedPartyContact" to cleanContact,
                "requirePhoneVerification" to false,
                "requireFreshApproval" to true,
                "contractType" to original.contractType,
                "title" to cleanTitle,
                "terms" to combinedTerms,
                "amount" to newAmount,
                "currency" to cleanCurrency,
                "dueDate" to cleanDue,
                "status" to status,
                "snapshotHash" to snapshotHash,
                "version" to version,
                "attachmentHashes" to emptyList<String>(),
                "authenticityRefCode" to refCode,
                "attachmentCount" to 0L,
                "signatureCount" to 0L,
                "category" to original.effectiveCategoryEnum.name,
                "tags" to original.tags,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            runCatching {
                approvalEngine.publishAuthenticityProof(
                    contractId = contractId,
                    agreementTitle = cleanTitle,
                    contractType = original.contractType,
                    snapshotHash = snapshotHash,
                    version = version,
                    status = status,
                    signatureCount = 0L,
                    approvalCount = 0L,
                    existingRefCode = refCode
                )
            }
            val (_, channel) = AgreementFormatters.normalizeContactAndChannel(cleanContact)
            val invitePayload = mapOf(
                "contractId" to contractId,
                "creatorId" to uid,
                "creatorName" to creatorName,
                "contractTitle" to cleanTitle,
                "contractType" to original.contractType,
                "invitedName" to cleanParty.takeIf { it.isNotBlank() },
                "invitedContact" to cleanContact.takeIf { it.isNotBlank() },
                "inviteChannel" to channel,
                "shareLink" to AgreementFormatters.buildSecureInviteLink(inviteCode),
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            db.collection("invites").document(inviteCode).set(invitePayload).await()

            appendAuditLog(
                contractId = contractId,
                memberUids = memberUids,
                action = "AMENDMENT_CREATED",
                summary = "إنشاء ملحق جديد مرتبط بالعقد الموقع (${original.id.take(8)}) مع حفظ جميع التوقيعات التاريخية للأصل دون تغيير",
                snapshotHash = snapshotHash
            )
            Result.success(contractId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDraftContract(contract: ContractRecord): Result<Unit> {
        val path = "contracts/${contract.id}"
        return try {
            val uid = requireUserId()
            check(contract.creatorId == uid && contract.signatureCount == 0L && contract.statusEnum == ContractStatus.DRAFT) {
                "Only unsigned drafts can be deleted"
            }
            if (contract.inviteCode.isNotBlank()) {
                runCatching { db.collection("invites").document(contract.inviteCode).delete().await() }
            }
            db.collection("contracts").document(contract.id).delete().await()
            localCache?.deleteContract(contract.id)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun joinContractByInviteCode(rawCode: String): Result<String> {
        val code = rawCode.trim().uppercase().replace(" ", "")
        var path = "invites/$code"
        return try {
            val user = requireUser()
            val uid = user.uid
            require(code.length in 6..24 && code.matches(Regex("^[A-Z0-9\\-]+$"))) {
                "كود الدعوة غير صالح"
            }
            val inviteSnap = db.collection("invites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("لم يتم العثور على دعوة بهذا الكود."))
            }
            val invite = inviteSnap.toObject(InviteLookup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalArgumentException("بيانات الدعوة غير مكتملة."))

            val contractId = invite.contractId
            path = "contracts/$contractId"
            val contractRef = db.collection("contracts").document(contractId)

            val existingSnap = runCatching { contractRef.get().await() }.getOrNull()
            if (existingSnap != null && existingSnap.exists()) {
                val existingContract = existingSnap.toObject(
                    ContractRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (existingContract != null && existingContract.memberUids.size == 2) {
                    ensureBilateralSpaceAndLinkHistory(existingContract, user)
                }
                return Result.success(contractId)
            }

            contractRef.update(
                mapOf(
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "status" to ContractStatus.PENDING_APPROVALS.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val joinedSnap = contractRef.get().await()
            val joinedContract = joinedSnap.toObject(
                ContractRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (joinedContract != null) {
                val joinerName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "المدعو").take(80)
                appendAuditLog(
                    contractId = contractId,
                    memberUids = joinedContract.memberUids,
                    action = "PARTY_JOINED",
                    summary = "انضم الطرف $joinerName للمراجعة والتوقيع",
                    snapshotHash = joinedContract.snapshotHash
                )
                val linkedSpaceId = ensureBilateralSpaceAndLinkHistory(joinedContract, user)
                if (!linkedSpaceId.isNullOrBlank()) {
                    recordSpaceActivity(
                        spaceId = linkedSpaceId,
                        memberUids = joinedContract.memberUids,
                        eventType = SpaceActivityEventType.PARTY_JOINED,
                        summary = "انضم $joinerName إلى العقد «${joinedContract.title}» والمساحة المشتركة",
                        targetId = contractId,
                        targetTitle = joinedContract.title
                    )
                }
            }

            Result.success(contractId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureBilateralSpaceAndLinkHistory(
        contract: ContractRecord,
        currentUser: FirebaseUser
    ): String? {
        if (contract.memberUids.size != 2) return null
        val uidA = contract.memberUids[0]
        val uidB = contract.memberUids[1]
        if (uidA == uidB) return null

        val sortedUids = listOf(uidA, uidB).sorted()
        val spaceId = AgreementFormatters.canonicalSpaceId(uidA, uidB)
        val myUid = currentUser.uid
        val myName = (currentUser.displayName?.takeIf { it.isNotBlank() }
            ?: currentUser.email?.substringBefore("@")
            ?: "طرف").take(80)
        val myEmail = (currentUser.email ?: "user@etafaqna.app").take(120)

        val creatorName = contract.creatorName.ifBlank { "الطرف الأول" }.take(80)
        val creatorEmail = contract.creatorEmail.ifBlank { "creator@etafaqna.app" }.take(120)
        val otherName = if (myUid == contract.creatorId) {
            contract.invitedPartyName.ifBlank { "الطرف الثاني" }.take(80)
        } else {
            creatorName
        }

        val nameByUid = mapOf(
            contract.creatorId to creatorName,
            myUid to myName
        )
        val emailByUid = mapOf(
            contract.creatorId to creatorEmail,
            myUid to myEmail
        )

        val orderedNames = sortedUids.map { uid ->
            nameByUid[uid] ?: otherName
        }
        val orderedEmails = sortedUids.map { uid ->
            emailByUid[uid] ?: "party@etafaqna.app"
        }
        val spaceTitle = "مساحة ${orderedNames[0]} و ${orderedNames[1]}".take(140)

        return runCatching {
            val spaceRef = db.collection("spaces").document(spaceId)
            val spaceSnap = spaceRef.get().await()
            if (!spaceSnap.exists()) {
                val payload = mapOf(
                    "memberUids" to sortedUids,
                    "title" to spaceTitle,
                    "partyNames" to orderedNames,
                    "partyEmails" to orderedEmails,
                    "lastContractTitle" to contract.title.take(120),
                    "documentCount" to 0L,
                    "paymentMemoCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                spaceRef.set(payload).await()
                recordSpaceActivity(
                    spaceId = spaceId,
                    memberUids = sortedUids,
                    eventType = SpaceActivityEventType.SPACE_CREATED,
                    summary = "تم إنشاء المساحة المشتركة بين ${orderedNames[0]} و ${orderedNames[1]}",
                    targetId = contract.id,
                    targetTitle = contract.title
                )
            } else {
                spaceRef.update(
                    mapOf(
                        "title" to spaceTitle,
                        "partyNames" to orderedNames,
                        "partyEmails" to orderedEmails,
                        "lastContractTitle" to contract.title.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Link this contract AND any past contracts between the exact same two parties into this Shared Space
            val myContracts = db.collection("contracts")
                .whereArrayContains("memberUids", myUid)
                .get()
                .await()
            myContracts.documents.forEach { doc ->
                val members = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                val existingSpaceId = doc.getString("spaceId")
                if (members.size == 2 && members.containsAll(sortedUids) && existingSpaceId != spaceId) {
                    doc.reference.update(
                        mapOf(
                            "spaceId" to spaceId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            spaceId
        }.getOrNull()
    }

    suspend fun updateContractCategorization(
        contract: ContractRecord,
        category: DocumentCategory,
        tags: List<String>
    ): Result<Unit> {
        val path = "contracts/${contract.id}"
        return try {
            val uid = requireUserId()
            check(uid in contract.memberUids) { "ليست لديك صلاحية تعديل تصنيف هذا العقد." }
            check(contract.statusEnum != ContractStatus.COMPLETED) {
                "لا يمكن تعديل العقد بعد إتمامه."
            }
            val cleanTags = DocumentTagHelper.normalizeTags(tags)
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "category" to category.name,
                    "tags" to cleanTags,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            localCache?.cacheContract(
                contract.copy(category = category.name, tags = cleanTags)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addSpaceDocument(
        space: SharedSpace,
        title: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sha256Hash: String,
        previewBase64: String?,
        extractedText: String? = null,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ): Result<Unit> {
        val path = "spaces/${space.id}/documents"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(uid in space.memberUids && space.memberUids.size == 2) {
                "يجب أن تكون عضوًا في هذه المساحة المشتركة لإضافة مستند."
            }
            val uploaderName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val cleanTitle = title.trim().ifBlank { fileName.substringBeforeLast('.') }.take(120)
            val cleanOcr = extractedText?.trim()?.takeIf { it.isNotBlank() }?.take(19_500)
            val resolvedCategory = category ?: DocumentTagHelper.suggestCategory(
                title = cleanTitle,
                fileName = fileName,
                extractedText = cleanOcr
            )
            val cleanTags = if (tags.isEmpty()) {
                DocumentTagHelper.suggestTags(resolvedCategory, cleanTitle, fileName, cleanOcr)
            } else {
                DocumentTagHelper.normalizeTags(tags)
            }

            val docRef = db.collection("spaces").document(space.id).collection("documents").document()
            val payload = mapOf(
                "spaceId" to space.id,
                "uploadedByUid" to uid,
                "uploadedByName" to uploaderName,
                "memberUids" to space.memberUids,
                "title" to cleanTitle,
                "fileName" to fileName.take(120),
                "mimeType" to mimeType.take(64),
                "sizeBytes" to sizeBytes.coerceIn(1L, 25_000_000L),
                "sha256Hash" to sha256Hash.take(128),
                "previewBase64" to previewBase64?.take(120_000),
                "extractedText" to cleanOcr,
                "category" to resolvedCategory.name,
                "tags" to cleanTags,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            localCache?.cacheSpaceDocument(
                SpaceDocument(
                    id = docRef.id,
                    spaceId = space.id,
                    uploadedByUid = uid,
                    uploadedByName = uploaderName,
                    memberUids = space.memberUids,
                    title = cleanTitle,
                    fileName = fileName.take(120),
                    mimeType = mimeType.take(64),
                    sizeBytes = sizeBytes.coerceIn(1L, 25_000_000L),
                    sha256Hash = sha256Hash.take(128),
                    previewBase64 = previewBase64?.take(120_000),
                    extractedText = cleanOcr,
                    category = resolvedCategory.name,
                    tags = cleanTags,
                    createdAt = com.google.firebase.Timestamp.now()
                )
            )
            db.collection("spaces").document(space.id).update(
                mapOf(
                    "documentCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.DOCUMENT_UPLOADED,
                summary = "رفع مستند جديد: $cleanTitle · ${resolvedCategory.shortLabel} (${fileName.take(50)})",
                targetId = docRef.id,
                targetTitle = cleanTitle
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSpaceDocumentCategorization(
        space: SharedSpace,
        document: SpaceDocument,
        category: DocumentCategory,
        tags: List<String>
    ): Result<Unit> {
        val path = "spaces/${space.id}/documents/${document.id}"
        return try {
            val uid = requireUserId()
            check(uid in space.memberUids && uid in document.memberUids) {
                "يجب أن تكون عضوًا في هذه المساحة المشتركة لتحديث تصنيف المستند."
            }
            val cleanTags = DocumentTagHelper.normalizeTags(tags)
            db.collection("spaces").document(space.id)
                .collection("documents").document(document.id)
                .update(
                    mapOf(
                        "category" to category.name,
                        "tags" to cleanTags
                    )
                ).await()
            localCache?.updateSpaceDocumentCategorization(document.id, category.name, cleanTags)
            val docLabel = document.title.ifBlank { document.fileName }
            val tagsSuffix = if (cleanTags.isNotEmpty()) " (${cleanTags.joinToString("، ")})" else ""
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.DOCUMENT_ANNOTATED,
                summary = "تحديث تصنيف «$docLabel» إلى ${category.displayLabel}$tagsSuffix",
                targetId = document.id,
                targetTitle = docLabel
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSpaceDocument(space: SharedSpace, doc: SpaceDocument): Result<Unit> {
        val path = "spaces/${space.id}/documents/${doc.id}"
        return try {
            val uid = requireUserId()
            check(doc.uploadedByUid == uid && uid in space.memberUids) {
                "رافع المستند فقط يمكنه حذفه."
            }
            db.collection("spaces").document(space.id)
                .collection("documents").document(doc.id)
                .delete().await()
            localCache?.deleteSpaceDocument(doc.id)
            db.collection("spaces").document(space.id).update(
                mapOf(
                    "documentCount" to (space.documentCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.DOCUMENT_DELETED,
                summary = "حذف مستند: ${doc.title.ifBlank { doc.fileName }}",
                targetId = doc.id,
                targetTitle = doc.title.ifBlank { doc.fileName }
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addSpaceDocumentAnnotation(
        space: SharedSpace,
        document: SpaceDocument,
        type: DocumentAnnotationType,
        colorHex: String,
        xNorm: Double,
        yNorm: Double,
        widthNorm: Double?,
        heightNorm: Double?,
        text: String
    ): Result<Unit> {
        val path = "spaces/${space.id}/documentAnnotations"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(uid in space.memberUids && space.memberUids.size == 2) {
                "يجب أن تكون عضوًا في هذه المساحة المشتركة لإضافة ملاحظات أو أختام."
            }
            val authorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val cleanText = text.trim().take(400)
            val safeColor = colorHex.trim().ifBlank { "#F59E0B" }.take(16)
            val safeX = xNorm.coerceIn(0.0, 1.0)
            val safeY = yNorm.coerceIn(0.0, 1.0)
            val safeW = widthNorm?.coerceIn(0.02, 1.0)
            val safeH = heightNorm?.coerceIn(0.02, 1.0)

            val annRef = db.collection("spaces").document(space.id)
                .collection("documentAnnotations").document()
            val payload = mapOf(
                "spaceId" to space.id,
                "documentId" to document.id,
                "memberUids" to space.memberUids,
                "authorUid" to uid,
                "authorName" to authorName,
                "annotationType" to type.name,
                "colorHex" to safeColor,
                "xNorm" to safeX,
                "yNorm" to safeY,
                "widthNorm" to safeW,
                "heightNorm" to safeH,
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            annRef.set(payload).await()
            val docLabel = document.title.ifBlank { document.fileName }
            val snippet = cleanText.takeIf { it.isNotBlank() }?.let { ": ${it.take(60)}" }.orEmpty()
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.DOCUMENT_ANNOTATED,
                summary = "أضاف ${type.displayLabel} على «$docLabel»$snippet",
                targetId = document.id,
                targetTitle = docLabel
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSpaceDocumentAnnotation(
        space: SharedSpace,
        annotation: SpaceDocumentAnnotation
    ): Result<Unit> {
        val path = "spaces/${space.id}/documentAnnotations/${annotation.id}"
        return try {
            val uid = requireUserId()
            check(annotation.authorUid == uid && uid in space.memberUids) {
                "صاحب الملاحظة أو الختم فقط يمكنه حذفه."
            }
            db.collection("spaces").document(space.id)
                .collection("documentAnnotations").document(annotation.id)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordSpaceActivity(
        spaceId: String,
        memberUids: List<String>,
        eventType: SpaceActivityEventType,
        summary: String,
        targetId: String? = null,
        targetTitle: String? = null
    ): Result<Unit> {
        val path = "spaces/$spaceId/activityLogs"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(memberUids.size == 2 && uid in memberUids) {
                "يجب أن تكون عضوًا في المساحة لتسجيل النشاط."
            }
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val cleanTargetId = targetId?.trim()?.takeIf {
                it.isNotEmpty() && it.length <= 128 && it.matches(Regex("^[a-zA-Z0-9_\\-]+$"))
            }
            val cleanTargetTitle = targetTitle?.trim()?.takeIf { it.isNotEmpty() }?.take(140)
            val logRef = db.collection("spaces").document(spaceId).collection("activityLogs").document()
            val payload = mapOf(
                "spaceId" to spaceId,
                "actorUid" to uid,
                "actorName" to actorName,
                "memberUids" to memberUids,
                "eventType" to eventType.name,
                "targetId" to cleanTargetId,
                "targetTitle" to cleanTargetTitle,
                "summary" to summary.trim().ifBlank { eventType.displayLabel }.take(280),
                "deviceInfo" to CryptoAndPdfUtils.deviceModelString(),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            logRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createPaymentMemo(
        space: SharedSpace,
        title: String,
        amount: Double,
        currency: String,
        payerUid: String,
        payerName: String,
        dueDate: String?,
        note: String?,
        linkedContractId: String? = null
    ): Result<Unit> {
        val path = "spaces/${space.id}/paymentMemos"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(uid in space.memberUids && space.memberUids.size == 2) {
                "يجب أن تكون عضوًا في هذه المساحة."
            }
            require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من صفر." }
            val creatorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val memoRef = db.collection("spaces").document(space.id).collection("paymentMemos").document()
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(1000)
            val cleanLinked = linkedContractId?.trim()?.takeIf { it.isNotEmpty() }

            val payload = mapOf(
                "spaceId" to space.id,
                "createdByUid" to uid,
                "createdByName" to creatorName,
                "memberUids" to space.memberUids,
                "title" to title.trim().take(120),
                "amount" to amount,
                "currency" to currency.trim().ifBlank { "جنيه" }.take(16),
                "payerUid" to payerUid.take(128),
                "payerName" to payerName.trim().ifBlank { "طرف" }.take(80),
                "dueDate" to cleanDue,
                "status" to PaymentMemoStatus.PENDING.name,
                "note" to cleanNote,
                "linkedContractId" to cleanLinked,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            memoRef.set(payload).await()
            db.collection("spaces").document(space.id).update(
                mapOf(
                    "paymentMemoCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.PAYMENT_MEMO_ADDED,
                summary = "إضافة مذكرة دفع: ${title.trim().take(80)} (${AgreementFormatters.formatAmount(amount)} ${currency.trim().ifBlank { "جنيه" }})",
                targetId = memoRef.id,
                targetTitle = title.trim().take(140)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markPaymentMemoPaid(space: SharedSpace, memo: PaymentMemo): Result<Unit> {
        val path = "spaces/${space.id}/paymentMemos/${memo.id}"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(uid in space.memberUids && memo.statusEnum == PaymentMemoStatus.PENDING) {
                "هذه المذكرة مسددة بالفعل."
            }
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val updatedNote = listOfNotNull(
                memo.note?.takeIf { it.isNotBlank() },
                "تم تأكيد السداد بواسطة $actorName"
            ).joinToString(" · ").take(1000)

            db.collection("spaces").document(space.id)
                .collection("paymentMemos").document(memo.id)
                .update(
                    mapOf(
                        "status" to PaymentMemoStatus.PAID.name,
                        "note" to updatedNote,
                        "paidAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.PAYMENT_MEMO_PAID,
                summary = "تم تأكيد سداد «${memo.title}»",
                targetId = memo.id,
                targetTitle = memo.title
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePaymentMemo(space: SharedSpace, memo: PaymentMemo): Result<Unit> {
        val path = "spaces/${space.id}/paymentMemos/${memo.id}"
        return try {
            val uid = requireUserId()
            check(memo.createdByUid == uid && memo.statusEnum == PaymentMemoStatus.PENDING) {
                "لا يمكن حذف مذكرة دفع بعد تأكيد سدادها."
            }
            db.collection("spaces").document(space.id)
                .collection("paymentMemos").document(memo.id)
                .delete().await()
            localCache?.deletePaymentMemo(memo.id)
            db.collection("spaces").document(space.id).update(
                mapOf(
                    "paymentMemoCount" to (space.paymentMemoCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun sendBilateralPaymentReminder(
        spaceId: String,
        memberUids: List<String>,
        contractId: String?,
        contractTitle: String,
        dueDate: String?,
        amount: Double?,
        currency: String,
        message: String,
        reminderType: String = "MANUAL_NUDGE",
        deterministicDocId: String? = null
    ): Result<Unit> {
        val path = "spaces/$spaceId/paymentReminders"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(memberUids.size == 2 && uid in memberUids) {
                "يجب أن تكون عضوًا في المساحة لإرسال تذكير دفع للطرفين."
            }
            val cleanSpaceId = spaceId.trim()
            val cleanTitle = contractTitle.trim().ifBlank { "موعد سداد مشترك" }.take(140)
            val cleanCurrency = currency.trim().ifBlank { "جنيه" }.take(16)
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanContractId = contractId?.trim()?.takeIf { it.isNotEmpty() }?.take(120)
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val colRef = db.collection("spaces").document(cleanSpaceId).collection("paymentReminders")

            val docRef = if (!deterministicDocId.isNullOrBlank()) {
                val safeId = deterministicDocId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(120)
                val target = colRef.document(safeId)
                // Skip if either party already triggered today's automatic reminder
                val existing = runCatching { target.get().await() }.getOrNull()
                if (existing != null && existing.exists()) {
                    return Result.success(Unit)
                }
                target
            } else {
                colRef.document()
            }

            val payload = mapOf(
                "spaceId" to cleanSpaceId,
                "contractId" to cleanContractId,
                "contractTitle" to cleanTitle,
                "dueDate" to cleanDue,
                "amount" to amount?.takeIf { it >= 0.0 },
                "currency" to cleanCurrency,
                "memberUids" to memberUids,
                "triggeredByUid" to uid,
                "triggeredByName" to actorName,
                "reminderType" to if (reminderType == "AUTO_DUE") "AUTO_DUE" else "MANUAL_NUDGE",
                "reminderKey" to docRef.id.take(140),
                "message" to message.trim().ifBlank { "تذكير بموعد السداد المتفق عليه" }.take(300),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            if (reminderType != "AUTO_DUE") {
                recordSpaceActivity(
                    spaceId = cleanSpaceId,
                    memberUids = memberUids,
                    eventType = SpaceActivityEventType.REMINDER_SENT,
                    summary = "إرسال تذكير دفع لـ «$cleanTitle»",
                    targetId = cleanContractId,
                    targetTitle = cleanTitle
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Ignore race-condition PERMISSION_DENIED when partner simultaneously created deterministic auto reminder
            if (deterministicDocId != null) {
                return Result.success(Unit)
            }
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addAttachment(
        contract: ContractRecord,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sha256Hash: String,
        previewBase64: String?,
        extractedText: String? = null,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ): Result<Unit> {
        val path = "contracts/${contract.id}/attachments"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(!contract.statusEnum.isLockedForEdits) { "Cannot attach files after signing" }
            val uploaderName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val cleanOcr = extractedText?.trim()?.takeIf { it.isNotBlank() }?.take(19_500)
            val resolvedCategory = category ?: DocumentTagHelper.suggestCategory(
                title = contract.title,
                fileName = fileName,
                extractedText = cleanOcr,
                contractType = contract.typeEnum
            )
            val cleanTags = if (tags.isEmpty()) {
                DocumentTagHelper.suggestTags(resolvedCategory, contract.title, fileName, cleanOcr)
            } else {
                DocumentTagHelper.normalizeTags(tags)
            }

            val attRef = db.collection("contracts").document(contract.id).collection("attachments").document()
            val payload = mapOf(
                "uploadedByUid" to uid,
                "uploadedByName" to uploaderName,
                "memberUids" to contract.memberUids,
                "fileName" to fileName.take(120),
                "mimeType" to mimeType.take(64),
                "sizeBytes" to sizeBytes.coerceIn(1L, 25_000_000L),
                "sha256Hash" to sha256Hash.take(128),
                "previewBase64" to previewBase64?.take(120_000),
                "extractedText" to cleanOcr,
                "category" to resolvedCategory.name,
                "tags" to cleanTags,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            attRef.set(payload).await()
            localCache?.cacheContractAttachment(
                contractId = contract.id,
                attachment = ContractAttachment(
                    id = attRef.id,
                    uploadedByUid = uid,
                    uploadedByName = uploaderName,
                    memberUids = contract.memberUids,
                    fileName = fileName.take(120),
                    mimeType = mimeType.take(64),
                    sizeBytes = sizeBytes.coerceIn(1L, 25_000_000L),
                    sha256Hash = sha256Hash.take(128),
                    previewBase64 = previewBase64?.take(120_000),
                    extractedText = cleanOcr,
                    category = resolvedCategory.name,
                    tags = cleanTags,
                    createdAt = com.google.firebase.Timestamp.now()
                )
            )
            val updatedHashes = (contract.attachmentHashes + sha256Hash.take(128)).distinct().take(50)
            val nextVersion = contract.effectiveVersion + 1L
            val nextHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(
                AgreementCanonicalInput(
                    contractType = contract.contractType,
                    title = contract.title,
                    terms = contract.terms,
                    amount = contract.amount,
                    currency = contract.currency,
                    dueDate = contract.dueDate,
                    version = nextVersion,
                    attachmentHashes = updatedHashes
                )
            )
            val refCode = contract.authenticityRefCode?.takeIf { it.isNotBlank() }
                ?: AgreementIntegrityEngine.generateAuthenticityRefCode(contract.id, nextHash)
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "attachmentCount" to FieldValue.increment(1L),
                    "attachmentHashes" to updatedHashes,
                    "snapshotHash" to nextHash,
                    "version" to nextVersion,
                    "signatureCount" to 0L,
                    "authenticityRefCode" to refCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                approvalEngine.invalidatePriorApprovalsIfChanged(contract.id, nextHash)
                approvalEngine.publishAuthenticityProof(
                    contractId = contract.id,
                    agreementTitle = contract.title,
                    contractType = contract.contractType,
                    snapshotHash = nextHash,
                    version = nextVersion,
                    status = contract.status,
                    signatureCount = 0L,
                    approvalCount = 0L,
                    existingRefCode = refCode
                )
            }

            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = "ATTACHMENT_ADDED",
                summary = "إرفاق مستند: ${fileName.take(60)} · ${resolvedCategory.shortLabel} (SHA-256: ${sha256Hash.take(10)}...)",
                snapshotHash = nextHash
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAttachmentCategorization(
        contract: ContractRecord,
        attachment: ContractAttachment,
        category: DocumentCategory,
        tags: List<String>
    ): Result<Unit> {
        val path = "contracts/${contract.id}/attachments/${attachment.id}"
        return try {
            val uid = requireUserId()
            check(uid in contract.memberUids && uid in attachment.memberUids) {
                "ليست لديك صلاحية تعديل تصنيف هذا المرفق."
            }
            check(!contract.statusEnum.isLockedForEdits) {
                "لا يمكن تعديل المرفقات بعد التوقيع."
            }
            val cleanTags = DocumentTagHelper.normalizeTags(tags)
            db.collection("contracts").document(contract.id)
                .collection("attachments").document(attachment.id)
                .update(
                    mapOf(
                        "category" to category.name,
                        "tags" to cleanTags
                    )
                ).await()
            localCache?.updateContractAttachmentCategorization(attachment.id, category.name, cleanTags)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAttachment(contract: ContractRecord, attachment: ContractAttachment): Result<Unit> {
        val path = "contracts/${contract.id}/attachments/${attachment.id}"
        return try {
            val uid = requireUserId()
            check(!contract.statusEnum.isLockedForEdits && attachment.uploadedByUid == uid) {
                "Cannot delete attachment"
            }
            db.collection("contracts").document(contract.id)
                .collection("attachments").document(attachment.id)
                .delete().await()
            localCache?.deleteContractAttachment(attachment.id)
            val updatedHashes = contract.attachmentHashes.filterNot { it.equals(attachment.sha256Hash, ignoreCase = true) }
            val nextVersion = contract.effectiveVersion + 1L
            val nextHash = AgreementIntegrityEngine.computeCanonicalSnapshotHash(
                AgreementCanonicalInput(
                    contractType = contract.contractType,
                    title = contract.title,
                    terms = contract.terms,
                    amount = contract.amount,
                    currency = contract.currency,
                    dueDate = contract.dueDate,
                    version = nextVersion,
                    attachmentHashes = updatedHashes
                )
            )
            val refCode = contract.authenticityRefCode?.takeIf { it.isNotBlank() }
                ?: AgreementIntegrityEngine.generateAuthenticityRefCode(contract.id, nextHash)
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "attachmentCount" to (contract.attachmentCount - 1L).coerceAtLeast(0L),
                    "attachmentHashes" to updatedHashes,
                    "snapshotHash" to nextHash,
                    "version" to nextVersion,
                    "signatureCount" to 0L,
                    "authenticityRefCode" to refCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                approvalEngine.invalidatePriorApprovalsIfChanged(contract.id, nextHash)
                approvalEngine.publishAuthenticityProof(
                    contractId = contract.id,
                    agreementTitle = contract.title,
                    contractType = contract.contractType,
                    snapshotHash = nextHash,
                    version = nextVersion,
                    status = contract.status,
                    signatureCount = 0L,
                    approvalCount = 0L,
                    existingRefCode = refCode
                )
            }
            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = "ATTACHMENT_REMOVED",
                summary = "حذف المرفق: ${attachment.fileName.take(60)}",
                snapshotHash = nextHash
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun signContract(
        contract: ContractRecord,
        signatureSvgPath: String,
        signatureImageBase64: String,
        signatureHash: String,
        userProfile: UserProfile?,
        strongAuthGrantId: String? = null
    ): Result<Unit> {
        val path = "contracts/${contract.id}/signatures"
        return try {
            val client = requireConfiguredRpClient()
            val grantId = strongAuthGrantId?.trim()?.takeIf { it.isNotEmpty() }
                ?: sessionSecurityManager?.consumeMatchingServerStrongAuthGrant(
                    expectedAction = "CONTRACT_SIGN",
                    expectedTargetId = contract.id,
                    expectedContractVersion = contract.effectiveVersion,
                    expectedSnapshotHash = contract.snapshotHash,
                    allowRecoveryCode = false
                )?.grantId
                ?: throw IllegalStateException("يلزم تصريح مصادقة قوي من الخادم (Passkey أو TOTP) قبل التوقيع الرقمي.")
            val user = requireUser()
            val uid = user.uid
            check(contract.statusEnum != ContractStatus.COMPLETED) { "Contract already completed" }
            require(signatureSvgPath.length in 3..25000) { "التوقيع غير صالح" }
            val cleanSigImage = signatureImageBase64.trim().takeIf { it.isNotEmpty() && it.length <= 80_000 }
            val cleanSigHash = signatureHash.trim().takeIf { it.length in 32..128 }
                ?: CryptoAndPdfUtils.sha256Hex("$signatureSvgPath|${contract.snapshotHash}|$uid")

            val signerName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "طرف").take(80)
            val verifiedPhone = (userProfile?.effectiveVerifiedPhone
                ?: user.phoneNumber?.takeIf { it.isNotBlank() })?.take(32)

            val idToken = requireIdToken()
            val signRes = client.signContract(
                firebaseIdToken = idToken,
                contractId = contract.id,
                signatureSvgPath = signatureSvgPath,
                signatureImageBase64 = cleanSigImage,
                signatureHash = cleanSigHash,
                signerName = signerName,
                verifiedPhone = verifiedPhone,
                deviceModel = CryptoAndPdfUtils.deviceModelString(),
                expectedSnapshotHash = contract.snapshotHash,
                strongAuthGrantId = grantId,
                sessionId = sessionSecurityManager?.currentSessionId
            ).getOrThrow()

            if (contract.memberUids.size == 2) {
                val linkedSpaceId = ensureBilateralSpaceAndLinkHistory(contract, user)
                    ?: contract.spaceId?.takeIf { it.isNotBlank() }
                if (!linkedSpaceId.isNullOrBlank()) {
                    recordSpaceActivity(
                        spaceId = linkedSpaceId,
                        memberUids = contract.memberUids,
                        eventType = SpaceActivityEventType.SIGNATURE_ADDED,
                        summary = "أضاف $signerName توقيعه الرقمي على «${contract.title}» (الحالة: ${signRes.contractStatus})",
                        targetId = contract.id,
                        targetTitle = contract.title
                    )
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markContractCompleted(contract: ContractRecord): Result<Unit> {
        val path = "contracts/${contract.id}"
        return try {
            val client = requireConfiguredRpClient()
            val user = requireUser()
            val uid = user.uid
            check(uid in contract.memberUids && contract.statusEnum == ContractStatus.SIGNED) {
                "Only signed contracts can be marked completed"
            }
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
            val idToken = requireIdToken()
            client.completeContract(
                firebaseIdToken = idToken,
                contractId = contract.id,
                actorName = actorName,
                deviceModel = CryptoAndPdfUtils.deviceModelString()
            ).getOrThrow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncSubcollectionMembership(contract: ContractRecord) {
        val uid = auth.currentUser?.uid ?: return
        if (contract.creatorId != uid || contract.memberUids.size <= 1) return
        val expected = contract.memberUids
        runCatching {
            if (rpClient?.isConfigured == true) {
                val idToken = requireIdToken()
                rpClient.syncSignatureMembers(idToken, contract.id)
            }
            val baseRef = db.collection("contracts").document(contract.id)
            // Legacy auditLogs & clientActivityLogs are immutable; only mutable attachment memberships are synced here.
            listOf("attachments").forEach { sub ->
                val docs = baseRef.collection(sub).whereArrayContains("memberUids", uid).get().await()
                docs.documents.forEach { d ->
                    val currentMembers = (d.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    if (!currentMembers.containsAll(expected)) {
                        d.reference.update("memberUids", expected).await()
                    }
                }
            }
        }
    }

    suspend fun fetchFormalContractBundle(contractId: String): Result<FormalContractBundle> {
        val path = "contracts/$contractId"
        return try {
            val uid = requireUserId()
            val contractRef = db.collection("contracts").document(contractId)
            val contractSnap = contractRef.get().await()
            val contract = contractSnap.toObject(
                ContractRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("لم يتم العثور على سجل العقد في Firestore."))

            check(uid in contract.memberUids) { "ليست لديك صلاحية الوصول لهذا العقد." }

            val signatures = contractRef.collection("signatures")
                .whereArrayContains("memberUids", uid)
                .get().await()
                .toObjects(ContractSignature::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.signedAt?.toDate()?.time ?: 0L }

            val attachments = contractRef.collection("attachments")
                .whereArrayContains("memberUids", uid)
                .get().await()
                .toObjects(ContractAttachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.createdAt?.toDate()?.time ?: 0L }

            suspend fun loadTaggedLogs(
                collectionName: String,
                trustSource: String,
                filterByMemberUids: Boolean
            ): List<ContractAuditLog> {
                return runCatching {
                    val query = if (filterByMemberUids) {
                        contractRef.collection(collectionName).whereArrayContains("memberUids", uid)
                    } else {
                        contractRef.collection(collectionName)
                    }
                    query.get().await()
                        .toObjects(ContractAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.copy(trustSource = trustSource) }
                }.getOrDefault(emptyList())
            }

            val auditLogs = (
                loadTaggedLogs("trustedAuditLogs", AuditTrustSource.SERVER_TRUSTED, filterByMemberUids = false) +
                    loadTaggedLogs("clientActivityLogs", AuditTrustSource.CLIENT_REPORTED, filterByMemberUids = false) +
                    loadTaggedLogs("auditLogs", AuditTrustSource.LEGACY_UNCLASSIFIED, filterByMemberUids = true)
                ).sortedBy { it.createdAt?.toDate()?.time ?: 0L }

            val sharedSpace = contract.spaceId?.takeIf { it.isNotBlank() }?.let { spaceId ->
                runCatching {
                    db.collection("spaces").document(spaceId).get().await()
                        .toObject(SharedSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull()
            }

            Result.success(
                FormalContractBundle(
                    contract = contract,
                    signatures = signatures,
                    attachments = attachments,
                    auditLogs = auditLogs,
                    sharedSpace = sharedSpace
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    private suspend fun appendAuditLog(
        contractId: String,
        memberUids: List<String>,
        action: String,
        summary: String,
        snapshotHash: String
    ) {
        val user = requireUser()
        val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)
        val logPayload = mapOf(
            "actorUid" to user.uid,
            "actorName" to actorName,
            "memberUids" to memberUids,
            "action" to action,
            "summary" to summary.take(240),
            "snapshotHash" to snapshotHash.take(128),
            "deviceInfo" to CryptoAndPdfUtils.deviceModelString(),
            "trustSource" to AuditTrustSource.CLIENT_REPORTED,
            "createdAt" to FieldValue.serverTimestamp()
        )
        db.collection("contracts").document(contractId)
            .collection("clientActivityLogs").document()
            .set(logPayload).await()
    }
}
