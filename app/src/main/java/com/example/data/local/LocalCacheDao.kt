package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalCacheDao {

    @Query("SELECT * FROM cached_contracts ORDER BY updatedAtMillis DESC")
    fun observeContracts(): Flow<List<CachedContractEntity>>

    @Query("SELECT * FROM cached_contracts WHERE id = :contractId LIMIT 1")
    fun observeContract(contractId: String): Flow<CachedContractEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContracts(items: List<CachedContractEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContract(item: CachedContractEntity)

    @Query("DELETE FROM cached_contracts WHERE id = :contractId")
    suspend fun deleteContractById(contractId: String)

    @Query("SELECT * FROM cached_shared_spaces ORDER BY updatedAtMillis DESC")
    fun observeSharedSpaces(): Flow<List<CachedSharedSpaceEntity>>

    @Query("SELECT * FROM cached_shared_spaces WHERE id = :spaceId LIMIT 1")
    fun observeSharedSpace(spaceId: String): Flow<CachedSharedSpaceEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSharedSpaces(items: List<CachedSharedSpaceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSharedSpace(item: CachedSharedSpaceEntity)

    @Query("SELECT * FROM cached_space_documents ORDER BY createdAtMillis DESC")
    fun observeAllSpaceDocuments(): Flow<List<CachedSpaceDocumentEntity>>

    @Query("SELECT * FROM cached_space_documents WHERE spaceId = :spaceId ORDER BY createdAtMillis DESC")
    fun observeSpaceDocuments(spaceId: String): Flow<List<CachedSpaceDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSpaceDocuments(items: List<CachedSpaceDocumentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSpaceDocument(item: CachedSpaceDocumentEntity)

    @Query("DELETE FROM cached_space_documents WHERE id = :docId")
    suspend fun deleteSpaceDocumentById(docId: String)

    @Query("UPDATE cached_space_documents SET extractedText = :text WHERE id = :docId")
    suspend fun updateSpaceDocumentOcrText(docId: String, text: String)

    @Query("UPDATE cached_space_documents SET category = :category, tagsJson = :tagsJson WHERE id = :docId")
    suspend fun updateSpaceDocumentCategorization(docId: String, category: String, tagsJson: String)

    @Query("SELECT * FROM cached_payment_memos WHERE spaceId = :spaceId ORDER BY status DESC, updatedAtMillis DESC")
    fun observePaymentMemos(spaceId: String): Flow<List<CachedPaymentMemoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPaymentMemos(items: List<CachedPaymentMemoEntity>)

    @Query("DELETE FROM cached_payment_memos WHERE id = :memoId")
    suspend fun deletePaymentMemoById(memoId: String)

    @Query("SELECT * FROM cached_contract_attachments ORDER BY createdAtMillis DESC")
    fun observeAllContractAttachments(): Flow<List<CachedContractAttachmentEntity>>

    @Query("SELECT * FROM cached_contract_attachments WHERE contractId = :contractId ORDER BY createdAtMillis DESC")
    fun observeContractAttachments(contractId: String): Flow<List<CachedContractAttachmentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContractAttachments(items: List<CachedContractAttachmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContractAttachment(item: CachedContractAttachmentEntity)

    @Query("DELETE FROM cached_contract_attachments WHERE id = :attachmentId")
    suspend fun deleteContractAttachmentById(attachmentId: String)

    @Query("UPDATE cached_contract_attachments SET extractedText = :text WHERE id = :attachmentId")
    suspend fun updateContractAttachmentOcrText(attachmentId: String, text: String)

    @Query("UPDATE cached_contract_attachments SET category = :category, tagsJson = :tagsJson WHERE id = :attachmentId")
    suspend fun updateContractAttachmentCategorization(attachmentId: String, category: String, tagsJson: String)

    @Query("SELECT * FROM cached_ai_analyses WHERE targetKey = :targetKey LIMIT 1")
    fun observeAiAnalysis(targetKey: String): Flow<CachedAiAnalysisEntity?>

    @Query("SELECT * FROM cached_ai_analyses WHERE targetKey = :targetKey LIMIT 1")
    suspend fun getAiAnalysis(targetKey: String): CachedAiAnalysisEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiAnalysis(entity: CachedAiAnalysisEntity)
}
