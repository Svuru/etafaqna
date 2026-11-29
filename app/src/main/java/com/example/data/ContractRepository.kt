package com.example.data

import android.content.Context
import com.example.R
import com.example.util.CryptoAndPdfUtils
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ContractRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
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

    fun observeSpaces(userId: String): Flow<List<SharedSpace>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "spaces"
        emitAll(
            db.collection("spaces")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SharedSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSpace(spaceId: String): Flow<SharedSpace?> = flow {
        val uid = requireUserId()
        val path = "spaces/$spaceId"
        emitAll(
            db.collection("spaces").document(spaceId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(SharedSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeContracts(userId: String): Flow<List<ContractRecord>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "contracts"
        emitAll(
            db.collection("contracts")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContractRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeContract(contractId: String): Flow<ContractRecord?> = flow {
        val uid = requireUserId()
        val path = "contracts/$contractId"
        emitAll(
            db.collection("contracts").document(contractId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ContractRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, path, uid)
                    throw error
                }
        )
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
        emitAll(
            db.collection("contracts").document(contractId).collection("attachments")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContractAttachment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAuditLogs(contractId: String, userId: String): Flow<List<ContractAuditLog>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Signed-in user mismatch" }
        val path = "contracts/$contractId/auditLogs"
        emitAll(
            db.collection("contracts").document(contractId).collection("auditLogs")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContractAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, uid)
                    throw error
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
            val linkedPhone = user.phoneNumber?.takeIf { it.isNotBlank() }?.take(32)
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to user.uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "phoneNumber" to linkedPhone,
                    "phoneVerified" to (linkedPhone != null),
                    "verificationStatus" to "unverified",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (linkedPhone != null) {
                    updates["phoneNumber"] = linkedPhone
                    updates["phoneVerified"] = true
                }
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

    suspend fun saveVerifiedPhoneNumber(phoneNumber: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val cleanPhone = phoneNumber.trim().take(32)
            require(cleanPhone.isNotBlank()) { "رقم الهاتف غير صالح" }
            db.collection("users").document(uid).update(
                mapOf(
                    "phoneNumber" to cleanPhone,
                    "phoneVerified" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveVerificationProof(proofHash: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            db.collection("users").document(uid).update(
                mapOf(
                    "verificationStatus" to "verified_id_selfie",
                    "verificationIdHash" to proofHash.take(128),
                    "verifiedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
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
            val uid = requireUserId()
            path = "users/$uid"
            db.collection("users").document(uid).update(
                mapOf(
                    "verificationStatus" to "unverified",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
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
        requirePhoneVerification: Boolean = false,
        spaceId: String? = null,
        partnerUid: String? = null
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
            val cleanTitle = title.trim().take(120)
            val cleanTerms = terms.trim().take(3000)
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanParty = invitedPartyName.trim().takeIf { it.isNotEmpty() }?.take(80)
            val cleanContact = invitedPartyContact.trim().takeIf { it.isNotEmpty() }?.take(120)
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
            val snapshotHash = CryptoAndPdfUtils.computeContractSnapshotHash(
                contractType = contractType.name,
                title = cleanTitle,
                terms = cleanTerms,
                amount = amount,
                currency = cleanCurrency,
                dueDate = cleanDue
            )

            val contractPayload = mapOf(
                "creatorId" to uid,
                "creatorName" to creatorName,
                "creatorEmail" to creatorEmail,
                "memberUids" to memberUids,
                "spaceId" to cleanSpaceId,
                "inviteCode" to inviteCode,
                "invitedPartyName" to cleanParty,
                "invitedPartyContact" to cleanContact,
                "requirePhoneVerification" to requirePhoneVerification,
                "contractType" to contractType.name,
                "title" to cleanTitle,
                "terms" to cleanTerms,
                "amount" to amount,
                "currency" to cleanCurrency,
                "dueDate" to cleanDue,
                "status" to status,
                "snapshotHash" to snapshotHash,
                "attachmentCount" to 0L,
                "signatureCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(contractPayload).await()

            val invitePayload = mapOf(
                "contractId" to contractId,
                "creatorId" to uid,
                "creatorName" to creatorName,
                "contractTitle" to cleanTitle,
                "contractType" to contractType.name,
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp()
            )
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
        requirePhoneVerification: Boolean = existing.requirePhoneVerification
    ): Result<Unit> {
        val path = "contracts/${existing.id}"
        return try {
            val uid = requireUserId()
            check(existing.creatorId == uid) { "Only creator can edit draft terms" }
            check(existing.signatureCount == 0L && !existing.statusEnum.isLockedForEdits) {
                "Contract is locked after signing"
            }

            val cleanTitle = title.trim().take(120)
            val cleanTerms = terms.trim().take(3000)
            val cleanDue = dueDate?.trim()?.takeIf { it.isNotEmpty() }?.take(20)
            val cleanParty = invitedPartyName.trim().take(80)
            val cleanContact = invitedPartyContact.trim().take(120)
            val cleanCurrency = currency.trim().ifBlank { "جنيه" }.take(16)
            val status = if (sendForApproval) ContractStatus.PENDING_APPROVALS.name else ContractStatus.DRAFT.name
            val snapshotHash = CryptoAndPdfUtils.computeContractSnapshotHash(
                contractType = contractType.name,
                title = cleanTitle,
                terms = cleanTerms,
                amount = amount,
                currency = cleanCurrency,
                dueDate = cleanDue
            )

            val updates = mutableMapOf<String, Any>(
                "invitedPartyName" to cleanParty,
                "invitedPartyContact" to cleanContact,
                "requirePhoneVerification" to requirePhoneVerification,
                "contractType" to contractType.name,
                "title" to cleanTitle,
                "terms" to cleanTerms,
                "currency" to cleanCurrency,
                "status" to status,
                "snapshotHash" to snapshotHash,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (amount != null) updates["amount"] = amount else updates["amount"] = FieldValue.delete()
            if (cleanDue != null) updates["dueDate"] = cleanDue else updates["dueDate"] = FieldValue.delete()

            db.collection("contracts").document(existing.id).update(updates).await()
            if (existing.inviteCode.isNotBlank()) {
                db.collection("invites").document(existing.inviteCode).update(
                    mapOf("contractTitle" to cleanTitle, "status" to "OPEN")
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
                ensureBilateralSpaceAndLinkHistory(joinedContract, user)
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
        val spaceId = "${sortedUids[0]}_${sortedUids[1]}"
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
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                spaceRef.set(payload).await()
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

    suspend fun addAttachment(
        contract: ContractRecord,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sha256Hash: String,
        previewBase64: String?
    ): Result<Unit> {
        val path = "contracts/${contract.id}/attachments"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(!contract.statusEnum.isLockedForEdits) { "Cannot attach files after signing" }
            val uploaderName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "عضو").take(80)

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
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            attRef.set(payload).await()
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "attachmentCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = "ATTACHMENT_ADDED",
                summary = "إرفاق مستند: ${fileName.take(60)} (SHA-256: ${sha256Hash.take(10)}...)",
                snapshotHash = contract.snapshotHash
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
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
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "attachmentCount" to (contract.attachmentCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = "ATTACHMENT_REMOVED",
                summary = "حذف المرفق: ${attachment.fileName.take(60)}",
                snapshotHash = contract.snapshotHash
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
        userProfile: UserProfile?
    ): Result<Unit> {
        val path = "contracts/${contract.id}/signatures"
        return try {
            val user = requireUser()
            val uid = user.uid
            check(contract.statusEnum != ContractStatus.COMPLETED) { "Contract already completed" }
            if (contract.requirePhoneVerification && userProfile?.phoneVerified != true && user.phoneNumber.isNullOrBlank()) {
                return Result.failure(IllegalStateException("يتطلب هذا العقد توثيق رقم الهاتف برسالة SMS قبل التوقيع."))
            }
            require(signatureSvgPath.length in 3..25000) { "التوقيع غير صالح" }

            val signerName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore("@") ?: "طرف").take(80)
            val signerEmail = (user.email ?: "user@etafaqna.app").take(120)
            val verifiedPhone = (user.phoneNumber?.takeIf { it.isNotBlank() }
                ?: userProfile?.phoneNumber?.takeIf { userProfile.phoneVerified && it.isNotBlank() })?.take(32)
            val phoneVerified = verifiedPhone != null
            val role = if (uid == contract.creatorId) "CREATOR" else "COUNTERPARTY"
            val verificationStatus = if (userProfile?.isIdVerified == true) "verified_id_selfie" else "google_verified"
            val proofHash = userProfile?.verificationIdHash?.takeIf { it.isNotBlank() }

            val sigPayload = mapOf(
                "userId" to uid,
                "memberUids" to contract.memberUids,
                "signerName" to signerName,
                "signerEmail" to signerEmail,
                "verifiedPhone" to verifiedPhone,
                "phoneVerified" to phoneVerified,
                "role" to role,
                "signatureSvgPath" to signatureSvgPath,
                "deviceModel" to CryptoAndPdfUtils.deviceModelString(),
                "verificationStatus" to verificationStatus,
                "verificationProofHash" to proofHash,
                "contractHashAtSigning" to contract.snapshotHash,
                "acceptedTerms" to true,
                "signedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("contracts").document(contract.id)
                .collection("signatures").document(uid)
                .set(sigPayload).await()

            val newSigCount = contract.signatureCount + 1L
            val nextStatus = if (newSigCount >= 2L) {
                ContractStatus.SIGNED.name
            } else {
                ContractStatus.PENDING_APPROVALS.name
            }

            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "signatureCount" to FieldValue.increment(1L),
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = if (nextStatus == ContractStatus.SIGNED.name) "LOCKED" else "SIGNED",
                summary = if (nextStatus == ContractStatus.SIGNED.name) {
                    "تم توقيع $signerName وقفل العقد بالبصمة الرقمية"
                } else {
                    "تم توقيع $signerName (بانتظار توقيع الطرف الآخر)"
                },
                snapshotHash = contract.snapshotHash
            )

            if (contract.memberUids.size == 2) {
                ensureBilateralSpaceAndLinkHistory(contract, user)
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
            val uid = requireUserId()
            check(uid in contract.memberUids && contract.statusEnum == ContractStatus.SIGNED) {
                "Only signed contracts can be marked completed"
            }
            db.collection("contracts").document(contract.id).update(
                mapOf(
                    "status" to ContractStatus.COMPLETED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(
                contractId = contract.id,
                memberUids = contract.memberUids,
                action = "COMPLETED",
                summary = "تم إتمام تنفيذ العقد وإغلاقه نهائيًا",
                snapshotHash = contract.snapshotHash
            )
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
            val baseRef = db.collection("contracts").document(contract.id)
            listOf("signatures", "attachments", "auditLogs").forEach { sub ->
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
            "createdAt" to FieldValue.serverTimestamp()
        )
        db.collection("contracts").document(contractId)
            .collection("auditLogs").document()
            .set(logPayload).await()
    }
}
