package com.example.data.local

import com.example.ai.AiKeyAmount
import com.example.ai.AiKeyDate
import com.example.ai.AiObligationItem
import com.example.ai.AiSummaryResult
import com.example.data.ContractAttachment
import com.example.data.ContractRecord
import com.example.data.PaymentMemo
import com.example.data.PaymentMemoStatus
import com.example.data.SharedSpace
import com.example.data.SpaceDocument
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class OfflineCacheRepository(private val dao: LocalCacheDao) {

    private val json = Json { ignoreUnknownKeys = true }

    fun observeContracts(userId: String): Flow<List<ContractRecord>> {
        return dao.observeContracts().map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }
        }
    }

    fun observeContract(contractId: String): Flow<ContractRecord?> {
        return dao.observeContract(contractId).map { entity ->
            entity?.let { it.toDomain(decodeStringList(it.memberUidsJson)) }
        }
    }

    suspend fun cacheContracts(contracts: List<ContractRecord>) {
        if (contracts.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.upsertContracts(contracts.map { it.toEntity(now) })
    }

    suspend fun cacheContract(contract: ContractRecord) {
        dao.upsertContract(contract.toEntity(System.currentTimeMillis()))
    }

    suspend fun deleteContract(contractId: String) {
        dao.deleteContractById(contractId)
    }

    fun observeSpaces(userId: String): Flow<List<SharedSpace>> {
        return dao.observeSharedSpaces().map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }
        }
    }

    fun observeSpace(spaceId: String): Flow<SharedSpace?> {
        return dao.observeSharedSpace(spaceId).map { entity ->
            entity?.let { it.toDomain(decodeStringList(it.memberUidsJson)) }
        }
    }

    suspend fun cacheSpaces(spaces: List<SharedSpace>) {
        if (spaces.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.upsertSharedSpaces(spaces.map { it.toEntity(now) })
    }

    suspend fun cacheSpace(space: SharedSpace) {
        dao.upsertSharedSpace(space.toEntity(System.currentTimeMillis()))
    }

    fun observeSpaceDocuments(spaceId: String, userId: String): Flow<List<SpaceDocument>> {
        return dao.observeSpaceDocuments(spaceId).map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }
        }
    }

    fun observeAllUserSpaceDocuments(userId: String): Flow<List<SpaceDocument>> {
        return dao.observeAllSpaceDocuments().map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }
        }
    }

    suspend fun cacheSpaceDocuments(spaceId: String, docs: List<SpaceDocument>) {
        if (docs.isEmpty()) return
        val existingById = dao.observeSpaceDocuments(spaceId).first().associateBy { it.id }
        val now = System.currentTimeMillis()
        dao.upsertSpaceDocuments(
            docs.map { doc ->
                val preservedOcr = doc.extractedText?.takeIf { it.isNotBlank() }
                    ?: existingById[doc.id]?.extractedText
                doc.copy(extractedText = preservedOcr).toEntity(now)
            }
        )
    }

    suspend fun cacheSpaceDocument(doc: SpaceDocument) {
        dao.upsertSpaceDocument(doc.toEntity(System.currentTimeMillis()))
    }

    suspend fun deleteSpaceDocument(docId: String) {
        dao.deleteSpaceDocumentById(docId)
    }

    suspend fun updateSpaceDocumentOcrText(docId: String, text: String) {
        dao.updateSpaceDocumentOcrText(docId, text)
    }

    suspend fun updateSpaceDocumentCategorization(docId: String, category: String, tags: List<String>) {
        dao.updateSpaceDocumentCategorization(docId, category, json.encodeToString(tags))
    }

    fun observePaymentMemos(spaceId: String, userId: String): Flow<List<PaymentMemo>> {
        return dao.observePaymentMemos(spaceId).map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }.sortedWith(
                compareBy<PaymentMemo> { it.statusEnum == PaymentMemoStatus.PAID }
                    .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
            )
        }
    }

    suspend fun cachePaymentMemos(memos: List<PaymentMemo>) {
        if (memos.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.upsertPaymentMemos(memos.map { it.toEntity(now) })
    }

    suspend fun deletePaymentMemo(memoId: String) {
        dao.deletePaymentMemoById(memoId)
    }

    fun observeContractAttachments(contractId: String, userId: String): Flow<List<ContractAttachment>> {
        return dao.observeContractAttachments(contractId).map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.toDomain(members) else null
            }
        }
    }

    fun observeAllUserContractAttachments(userId: String): Flow<List<Pair<String, ContractAttachment>>> {
        return dao.observeAllContractAttachments().map { entities ->
            entities.mapNotNull { entity ->
                val members = decodeStringList(entity.memberUidsJson)
                if (userId in members) entity.contractId to entity.toDomain(members) else null
            }
        }
    }

    suspend fun cacheContractAttachments(contractId: String, attachments: List<ContractAttachment>) {
        if (attachments.isEmpty()) return
        val existingById = dao.observeContractAttachments(contractId).first().associateBy { it.id }
        val now = System.currentTimeMillis()
        dao.upsertContractAttachments(
            attachments.map { att ->
                val preservedOcr = att.extractedText?.takeIf { it.isNotBlank() }
                    ?: existingById[att.id]?.extractedText
                att.copy(extractedText = preservedOcr).toEntity(contractId, now)
            }
        )
    }

    suspend fun cacheContractAttachment(contractId: String, attachment: ContractAttachment) {
        dao.upsertContractAttachment(attachment.toEntity(contractId, System.currentTimeMillis()))
    }

    suspend fun deleteContractAttachment(attachmentId: String) {
        dao.deleteContractAttachmentById(attachmentId)
    }

    suspend fun updateContractAttachmentOcrText(attachmentId: String, text: String) {
        dao.updateContractAttachmentOcrText(attachmentId, text)
    }

    suspend fun updateContractAttachmentCategorization(
        attachmentId: String,
        category: String,
        tags: List<String>
    ) {
        dao.updateContractAttachmentCategorization(attachmentId, category, json.encodeToString(tags))
    }

    fun observeAiAnalysis(targetKey: String): Flow<AiSummaryResult?> {
        return dao.observeAiAnalysis(targetKey).map { entity ->
            entity?.toDomain()
        }
    }

    suspend fun saveAiAnalysis(
        targetKey: String,
        targetId: String,
        targetType: String,
        result: AiSummaryResult
    ) {
        val entity = CachedAiAnalysisEntity(
            targetKey = targetKey,
            targetId = targetId,
            targetType = targetType,
            summary = result.summary,
            keyDatesJson = json.encodeToString(result.keyDates),
            keyAmountsJson = json.encodeToString(result.keyAmounts),
            obligationsJson = json.encodeToString(result.obligations),
            sourceHash = result.sourceHash,
            analyzedAtMillis = result.analyzedAtMillis
        )
        dao.upsertAiAnalysis(entity)
    }

    suspend fun toggleObligationCompleted(targetKey: String, obligationId: String) {
        val current = dao.getAiAnalysis(targetKey) ?: return
        val currentResult = current.toDomain()
        val updatedObligations = currentResult.obligations.map { item ->
            if (item.id == obligationId) item.copy(completed = !item.completed) else item
        }
        dao.upsertAiAnalysis(
            current.copy(obligationsJson = json.encodeToString(updatedObligations))
        )
    }

    private fun decodeStringList(raw: String): List<String> {
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun Long?.toTimestamp(): Timestamp? {
        val millis = this ?: return null
        if (millis <= 0L) return null
        return Timestamp(millis / 1000L, ((millis % 1000L) * 1_000_000L).toInt())
    }

    private fun ContractRecord.toEntity(now: Long) = CachedContractEntity(
        id = id,
        creatorId = creatorId,
        creatorName = creatorName,
        creatorEmail = creatorEmail,
        memberUidsJson = json.encodeToString(memberUids),
        spaceId = spaceId,
        inviteCode = inviteCode,
        invitedPartyName = invitedPartyName,
        invitedPartyContact = invitedPartyContact,
        requirePhoneVerification = requirePhoneVerification,
        contractType = contractType,
        title = title,
        terms = terms,
        amount = amount,
        currency = currency,
        dueDate = dueDate,
        status = status,
        snapshotHash = snapshotHash,
        attachmentCount = attachmentCount,
        signatureCount = signatureCount,
        category = category,
        tagsJson = json.encodeToString(tags),
        createdAtMillis = createdAt?.toDate()?.time,
        updatedAtMillis = updatedAt?.toDate()?.time ?: now,
        cachedAtMillis = now
    )

    private fun CachedContractEntity.toDomain(members: List<String>) = ContractRecord(
        id = id,
        creatorId = creatorId,
        creatorName = creatorName,
        creatorEmail = creatorEmail,
        memberUids = members,
        spaceId = spaceId,
        inviteCode = inviteCode,
        invitedPartyName = invitedPartyName,
        invitedPartyContact = invitedPartyContact,
        requirePhoneVerification = requirePhoneVerification,
        contractType = contractType,
        title = title,
        terms = terms,
        amount = amount,
        currency = currency,
        dueDate = dueDate,
        status = status,
        snapshotHash = snapshotHash,
        attachmentCount = attachmentCount,
        signatureCount = signatureCount,
        category = category,
        tags = decodeStringList(tagsJson),
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun SharedSpace.toEntity(now: Long) = CachedSharedSpaceEntity(
        id = id,
        memberUidsJson = json.encodeToString(memberUids),
        title = title,
        partyNamesJson = json.encodeToString(partyNames),
        partyEmailsJson = json.encodeToString(partyEmails),
        lastContractTitle = lastContractTitle,
        documentCount = documentCount,
        paymentMemoCount = paymentMemoCount,
        createdAtMillis = createdAt?.toDate()?.time,
        updatedAtMillis = updatedAt?.toDate()?.time ?: now,
        cachedAtMillis = now
    )

    private fun CachedSharedSpaceEntity.toDomain(members: List<String>) = SharedSpace(
        id = id,
        memberUids = members,
        title = title,
        partyNames = decodeStringList(partyNamesJson),
        partyEmails = decodeStringList(partyEmailsJson),
        lastContractTitle = lastContractTitle,
        documentCount = documentCount,
        paymentMemoCount = paymentMemoCount,
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun SpaceDocument.toEntity(now: Long) = CachedSpaceDocumentEntity(
        id = id,
        spaceId = spaceId,
        uploadedByUid = uploadedByUid,
        uploadedByName = uploadedByName,
        memberUidsJson = json.encodeToString(memberUids),
        title = title,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        sha256Hash = sha256Hash,
        previewBase64 = previewBase64,
        extractedText = extractedText,
        category = categoryEnum.name,
        tagsJson = json.encodeToString(tags),
        createdAtMillis = createdAt?.toDate()?.time ?: now,
        cachedAtMillis = now
    )

    private fun CachedSpaceDocumentEntity.toDomain(members: List<String>) = SpaceDocument(
        id = id,
        spaceId = spaceId,
        uploadedByUid = uploadedByUid,
        uploadedByName = uploadedByName,
        memberUids = members,
        title = title,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        sha256Hash = sha256Hash,
        previewBase64 = previewBase64,
        extractedText = extractedText,
        category = category,
        tags = decodeStringList(tagsJson),
        createdAt = createdAtMillis.toTimestamp()
    )

    private fun PaymentMemo.toEntity(now: Long) = CachedPaymentMemoEntity(
        id = id,
        spaceId = spaceId,
        createdByUid = createdByUid,
        createdByName = createdByName,
        memberUidsJson = json.encodeToString(memberUids),
        title = title,
        amount = amount,
        currency = currency,
        payerUid = payerUid,
        payerName = payerName,
        dueDate = dueDate,
        status = status,
        note = note,
        linkedContractId = linkedContractId,
        paidAtMillis = paidAt?.toDate()?.time,
        createdAtMillis = createdAt?.toDate()?.time,
        updatedAtMillis = updatedAt?.toDate()?.time ?: now,
        cachedAtMillis = now
    )

    private fun CachedPaymentMemoEntity.toDomain(members: List<String>) = PaymentMemo(
        id = id,
        spaceId = spaceId,
        createdByUid = createdByUid,
        createdByName = createdByName,
        memberUids = members,
        title = title,
        amount = amount,
        currency = currency,
        payerUid = payerUid,
        payerName = payerName,
        dueDate = dueDate,
        status = status,
        note = note,
        linkedContractId = linkedContractId,
        paidAt = paidAtMillis.toTimestamp(),
        createdAt = createdAtMillis.toTimestamp(),
        updatedAt = updatedAtMillis.toTimestamp()
    )

    private fun ContractAttachment.toEntity(contractId: String, now: Long) = CachedContractAttachmentEntity(
        id = id,
        contractId = contractId,
        uploadedByUid = uploadedByUid,
        uploadedByName = uploadedByName,
        memberUidsJson = json.encodeToString(memberUids),
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        sha256Hash = sha256Hash,
        previewBase64 = previewBase64,
        extractedText = extractedText,
        category = categoryEnum.name,
        tagsJson = json.encodeToString(tags),
        createdAtMillis = createdAt?.toDate()?.time ?: now,
        cachedAtMillis = now
    )

    private fun CachedContractAttachmentEntity.toDomain(members: List<String>) = ContractAttachment(
        id = id,
        uploadedByUid = uploadedByUid,
        uploadedByName = uploadedByName,
        memberUids = members,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        sha256Hash = sha256Hash,
        previewBase64 = previewBase64,
        extractedText = extractedText,
        category = category,
        tags = decodeStringList(tagsJson),
        createdAt = createdAtMillis.toTimestamp()
    )

    private fun CachedAiAnalysisEntity.toDomain(): AiSummaryResult {
        val dates = runCatching { json.decodeFromString<List<AiKeyDate>>(keyDatesJson) }.getOrDefault(emptyList())
        val amounts = runCatching { json.decodeFromString<List<AiKeyAmount>>(keyAmountsJson) }.getOrDefault(emptyList())
        val obligations = runCatching { json.decodeFromString<List<AiObligationItem>>(obligationsJson) }.getOrDefault(emptyList())
        return AiSummaryResult(
            summary = summary,
            keyDates = dates,
            keyAmounts = amounts,
            obligations = obligations,
            sourceHash = sourceHash,
            analyzedAtMillis = analyzedAtMillis
        )
    }
}
