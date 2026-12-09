package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_contracts")
data class CachedContractEntity(
    @PrimaryKey val id: String,
    val creatorId: String,
    val creatorName: String,
    val creatorEmail: String,
    val memberUidsJson: String,
    val spaceId: String?,
    val inviteCode: String,
    val invitedPartyName: String,
    val invitedPartyContact: String,
    val requirePhoneVerification: Boolean,
    val contractType: String,
    val title: String,
    val terms: String,
    val amount: Double?,
    val currency: String,
    val dueDate: String?,
    val status: String,
    val snapshotHash: String,
    val attachmentCount: Long,
    val signatureCount: Long,
    val category: String? = null,
    val tagsJson: String = "[]",
    val createdAtMillis: Long?,
    val updatedAtMillis: Long?,
    val cachedAtMillis: Long
)

@Entity(tableName = "cached_shared_spaces")
data class CachedSharedSpaceEntity(
    @PrimaryKey val id: String,
    val memberUidsJson: String,
    val title: String,
    val partyNamesJson: String,
    val partyEmailsJson: String,
    val lastContractTitle: String?,
    val documentCount: Long,
    val paymentMemoCount: Long,
    val createdAtMillis: Long?,
    val updatedAtMillis: Long?,
    val cachedAtMillis: Long
)

@Entity(tableName = "cached_space_documents")
data class CachedSpaceDocumentEntity(
    @PrimaryKey val id: String,
    val spaceId: String,
    val uploadedByUid: String,
    val uploadedByName: String,
    val memberUidsJson: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hash: String,
    val previewBase64: String?,
    val extractedText: String?,
    val category: String = "GENERAL",
    val tagsJson: String = "[]",
    val createdAtMillis: Long?,
    val cachedAtMillis: Long
)

@Entity(tableName = "cached_payment_memos")
data class CachedPaymentMemoEntity(
    @PrimaryKey val id: String,
    val spaceId: String,
    val createdByUid: String,
    val createdByName: String,
    val memberUidsJson: String,
    val title: String,
    val amount: Double,
    val currency: String,
    val payerUid: String,
    val payerName: String,
    val dueDate: String?,
    val status: String,
    val note: String?,
    val linkedContractId: String?,
    val paidAtMillis: Long?,
    val createdAtMillis: Long?,
    val updatedAtMillis: Long?,
    val cachedAtMillis: Long
)

@Entity(tableName = "cached_contract_attachments")
data class CachedContractAttachmentEntity(
    @PrimaryKey val id: String,
    val contractId: String,
    val uploadedByUid: String,
    val uploadedByName: String,
    val memberUidsJson: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hash: String,
    val previewBase64: String?,
    val extractedText: String?,
    val category: String = "GENERAL",
    val tagsJson: String = "[]",
    val createdAtMillis: Long?,
    val cachedAtMillis: Long
)

@Entity(tableName = "cached_ai_analyses")
data class CachedAiAnalysisEntity(
    @PrimaryKey val targetKey: String,
    val targetId: String,
    val targetType: String,
    val summary: String,
    val keyDatesJson: String,
    val keyAmountsJson: String,
    val obligationsJson: String,
    val sourceHash: String,
    val analyzedAtMillis: Long
)
