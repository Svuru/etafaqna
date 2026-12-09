package com.example.data

import android.content.Context
import android.net.Uri
import com.example.security.PdfEncryptionHelper
import com.example.util.CryptoAndPdfUtils
import com.example.util.NetworkMonitor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.storage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
enum class EncryptedPdfSyncItemState {
    PENDING,
    SYNCED,
    FAILED
}

@Serializable
data class EncryptedPdfSyncRecord(
    val recordId: String,
    val fileName: String,
    val scope: String,
    val parentId: String,
    val originalSha256: String,
    val originalSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val localEncryptedPath: String? = null,
    val storagePath: String? = null,
    val state: EncryptedPdfSyncItemState = EncryptedPdfSyncItemState.PENDING,
    val lastError: String? = null,
    val createdAtMs: Long = 0L,
    val syncedAtMs: Long? = null
)

data class EncryptedPdfSyncStatus(
    val pendingCount: Int = 0,
    val syncedCount: Int = 0,
    val failedCount: Int = 0,
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val lastErrorMessage: String? = null,
    val records: List<EncryptedPdfSyncRecord> = emptyList()
)

data class CloudUploadResult(
    val storagePath: String,
    val uploadedAtMs: Long
)

interface EncryptedPdfCloudUploader {
    fun currentUserId(): String?
    suspend fun uploadEncryptedPdf(
        uid: String,
        record: EncryptedPdfSyncRecord,
        encryptedFile: File
    ): Result<CloudUploadResult>
}

class FirebaseStoragePdfUploader : EncryptedPdfCloudUploader {
    override fun currentUserId(): String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()

    override suspend fun uploadEncryptedPdf(
        uid: String,
        record: EncryptedPdfSyncRecord,
        encryptedFile: File
    ): Result<CloudUploadResult> {
        return try {
            val safeUid = sanitizePathSegment(uid)
            val safeScope = sanitizePathSegment(record.scope)
            val safeParent = sanitizePathSegment(record.parentId)
            val safeHashPrefix = record.originalSha256.take(12).ifBlank { "sha256" }
            val storagePath = "encrypted_pdfs/$safeUid/$safeScope/$safeParent/${record.recordId}_$safeHashPrefix.pdf.enc"

            val storageRef = Firebase.storage.reference.child(storagePath)
            val metadata = storageMetadata {
                contentType = "application/octet-stream"
                setCustomMetadata("cipher", "AES-256-GCM")
                setCustomMetadata("originalFileName", record.fileName.take(100))
                setCustomMetadata("originalSha256", record.originalSha256)
                setCustomMetadata("originalSizeBytes", record.originalSizeBytes.toString())
                setCustomMetadata("encryptedSizeBytes", record.encryptedSizeBytes.toString())
                setCustomMetadata("scope", record.scope)
                setCustomMetadata("parentId", record.parentId)
                setCustomMetadata("encryptedAtMs", record.createdAtMs.toString())
            }

            storageRef.putFile(Uri.fromFile(encryptedFile), metadata).await()
            Result.success(
                CloudUploadResult(
                    storagePath = storagePath,
                    uploadedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(mapStorageError(e), e))
        }
    }

    private fun sanitizePathSegment(raw: String): String {
        return raw.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(64)
            .ifBlank { "default" }
    }

    private fun mapStorageError(error: Exception): String {
        val storageEx = error as? StorageException
        return when (storageEx?.errorCode) {
            StorageException.ERROR_NOT_AUTHORIZED ->
                "تم رفض الرفع من قواعد Firebase Storage؛ تأكد من تفعيل صلاحيات المستخدم في قواعد التخزين السحابي."
            StorageException.ERROR_BUCKET_NOT_FOUND,
            StorageException.ERROR_PROJECT_NOT_FOUND ->
                "لم يتم تفعيل حاوية Firebase Storage لهذا المشروع في وحدة تحكم Firebase بعد؛ تم حفظ النسخة المشفّرة محليًا لإعادة المزامنة لاحقًا."
            StorageException.ERROR_NOT_AUTHENTICATED ->
                "يجب تسجيل الدخول أولاً قبل رفع ملفات PDF المشفّرة إلى السحابة."
            StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                "انتهى وقت الاتصال أثناء المزامنة؛ سيُعاد الرفع تلقائيًا عند استقرار الشبكة."
            else -> error.localizedMessage ?: "تعذر رفع ملف PDF المشفّر إلى Firebase Storage."
        }
    }
}

class EncryptedPdfSyncManager(
    context: Context,
    private val settingsRepository: AppSettingsRepository,
    private val networkMonitor: NetworkMonitor? = null,
    private val uploader: EncryptedPdfCloudUploader = FirebaseStoragePdfUploader(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val appContext = context.applicationContext
    private val queueDir = File(appContext.filesDir, "encrypted_pdf_sync_queue").apply { mkdirs() }
    private val manifestFile = File(queueDir, "sync_manifest.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _status = MutableStateFlow(buildInitialStatus())
    val status: StateFlow<EncryptedPdfSyncStatus> = _status.asStateFlow()

    private fun buildInitialStatus(): EncryptedPdfSyncStatus {
        val records = loadManifestSync()
        return composeStatus(
            records = records,
            isSyncing = false,
            lastError = null
        )
    }

    fun onPdfFileReady(
        file: File,
        fileName: String = file.name,
        scopeTag: String,
        parentId: String,
        sha256Hash: String? = null
    ) {
        if (!settingsRepository.settings.value.autoSyncEncryptedPdfToStorage) return
        scope.launch {
            val bytes = runCatching {
                if (file.exists() && file.canRead()) file.readBytes() else null
            }.getOrNull() ?: return@launch
            enqueueAndMaybeSyncPdfBytes(
                pdfBytes = bytes,
                fileName = fileName,
                scopeTag = scopeTag,
                parentId = parentId,
                sha256Hash = sha256Hash
            )
        }
    }

    fun onPdfUriReady(
        context: Context,
        uri: Uri,
        fileName: String,
        scopeTag: String,
        parentId: String,
        sha256Hash: String? = null
    ) {
        if (!settingsRepository.settings.value.autoSyncEncryptedPdfToStorage) return
        val resolver = context.applicationContext.contentResolver
        scope.launch {
            val bytes = runCatching {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return@launch
            enqueueAndMaybeSyncPdfBytes(
                pdfBytes = bytes,
                fileName = fileName,
                scopeTag = scopeTag,
                parentId = parentId,
                sha256Hash = sha256Hash
            )
        }
    }

    suspend fun enqueueAndMaybeSyncPdfBytes(
        pdfBytes: ByteArray,
        fileName: String,
        scopeTag: String,
        parentId: String,
        sha256Hash: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!settingsRepository.settings.value.autoSyncEncryptedPdfToStorage) {
            return@withContext false
        }
        if (pdfBytes.isEmpty()) return@withContext false

        val cleanHash = sha256Hash?.takeIf { it.isNotBlank() } ?: CryptoAndPdfUtils.sha256Hex(pdfBytes)
        val normalizedName = fileName.trim()
            .ifBlank { "document.pdf" }
            .let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }

        val encryptedBytes = PdfEncryptionHelper.encryptPdfBytes(pdfBytes, appContext)
        val recordId = UUID.randomUUID().toString().replace("-", "").take(16)
        val encryptedFile = File(queueDir, "$recordId.pdf.enc")

        val shouldSyncNow = mutex.withLock {
            val current = loadManifestSync().toMutableList()
            val duplicate = current.firstOrNull { existing ->
                existing.originalSha256 == cleanHash &&
                    existing.scope == scopeTag &&
                    existing.parentId == parentId &&
                    (existing.state == EncryptedPdfSyncItemState.SYNCED ||
                        existing.state == EncryptedPdfSyncItemState.PENDING)
            }
            if (duplicate != null) {
                return@withLock false
            }

            encryptedFile.writeBytes(encryptedBytes)
            val newRecord = EncryptedPdfSyncRecord(
                recordId = recordId,
                fileName = normalizedName,
                scope = scopeTag,
                parentId = parentId,
                originalSha256 = cleanHash,
                originalSizeBytes = pdfBytes.size.toLong(),
                encryptedSizeBytes = encryptedBytes.size.toLong(),
                localEncryptedPath = encryptedFile.absolutePath,
                state = EncryptedPdfSyncItemState.PENDING,
                createdAtMs = System.currentTimeMillis()
            )
            current.add(0, newRecord)
            saveManifestSync(current.take(60))
            _status.value = composeStatus(
                records = current,
                isSyncing = _status.value.isSyncing,
                lastError = null
            )
            true
        }

        if (shouldSyncNow) {
            syncPendingNow()
        }
        true
    }

    suspend fun syncPendingNow(): Int = withContext(Dispatchers.IO) {
        if (!settingsRepository.settings.value.autoSyncEncryptedPdfToStorage) {
            return@withContext 0
        }
        val uid = uploader.currentUserId()?.takeIf { it.isNotBlank() } ?: return@withContext 0
        val online = networkMonitor?.isCurrentlyOnline() ?: true
        if (!online) {
            mutex.withLock {
                val records = loadManifestSync()
                _status.value = composeStatus(
                    records = records,
                    isSyncing = false,
                    lastError = if (records.any { it.state != EncryptedPdfSyncItemState.SYNCED }) {
                        "لا يوجد اتصال بالإنترنت حاليًا — ستُزامن ملفات PDF المشفّرة تلقائيًا فور عودة الشبكة."
                    } else null
                )
            }
            return@withContext 0
        }

        mutex.withLock {
            val records = loadManifestSync().toMutableList()
            val candidates = records.filter {
                it.state == EncryptedPdfSyncItemState.PENDING ||
                    it.state == EncryptedPdfSyncItemState.FAILED
            }
            if (candidates.isEmpty()) {
                _status.value = composeStatus(records = records, isSyncing = false, lastError = null)
                return@withLock 0
            }

            _status.value = composeStatus(records = records, isSyncing = true, lastError = null)
            var uploadedCount = 0
            var latestError: String? = null

            for (idx in records.indices) {
                val item = records[idx]
                if (item.state == EncryptedPdfSyncItemState.SYNCED) continue
                if (!settingsRepository.settings.value.autoSyncEncryptedPdfToStorage) break

                val encFile = item.localEncryptedPath?.let { File(it) }
                if (encFile == null || !encFile.exists()) {
                    records[idx] = item.copy(
                        state = EncryptedPdfSyncItemState.FAILED,
                        lastError = "لم يتم العثور على الملف المشفّر المحلي لإعادة رفعه."
                    )
                    continue
                }

                val uploadRes = uploader.uploadEncryptedPdf(uid, item, encFile)
                if (uploadRes.isSuccess) {
                    val result = uploadRes.getOrThrow()
                    runCatching { encFile.delete() }
                    records[idx] = item.copy(
                        state = EncryptedPdfSyncItemState.SYNCED,
                        storagePath = result.storagePath,
                        localEncryptedPath = null,
                        lastError = null,
                        syncedAtMs = result.uploadedAtMs
                    )
                    settingsRepository.setLastEncryptedPdfSyncAtMs(result.uploadedAtMs)
                    uploadedCount++
                } else {
                    val msg = uploadRes.exceptionOrNull()?.localizedMessage
                        ?: "تعذر رفع الملف المشفّر إلى Firebase Storage."
                    latestError = msg
                    records[idx] = item.copy(
                        state = EncryptedPdfSyncItemState.FAILED,
                        lastError = msg
                    )
                }
            }

            saveManifestSync(records)
            _status.value = composeStatus(
                records = records,
                isSyncing = false,
                lastError = latestError
            )
            uploadedCount
        }
    }

    private fun loadManifestSync(): List<EncryptedPdfSyncRecord> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val raw = manifestFile.readText()
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<EncryptedPdfSyncRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun saveManifestSync(records: List<EncryptedPdfSyncRecord>) {
        runCatching {
            manifestFile.parentFile?.mkdirs()
            manifestFile.writeText(json.encodeToString(records))
        }
    }

    private fun composeStatus(
        records: List<EncryptedPdfSyncRecord>,
        isSyncing: Boolean,
        lastError: String?
    ): EncryptedPdfSyncStatus {
        val pending = records.count { it.state == EncryptedPdfSyncItemState.PENDING }
        val synced = records.count { it.state == EncryptedPdfSyncItemState.SYNCED }
        val failed = records.count { it.state == EncryptedPdfSyncItemState.FAILED }
        val latestSyncedAt = maxOf(
            settingsRepository.settings.value.lastEncryptedPdfSyncAtMs,
            records.mapNotNull { it.syncedAtMs }.maxOrNull() ?: 0L
        )
        return EncryptedPdfSyncStatus(
            pendingCount = pending + failed,
            syncedCount = synced,
            failedCount = failed,
            isSyncing = isSyncing,
            lastSyncedAtMs = latestSyncedAt,
            lastErrorMessage = lastError,
            records = records
        )
    }
}
