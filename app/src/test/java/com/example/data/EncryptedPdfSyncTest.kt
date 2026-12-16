package com.example.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.PdfEncryptionHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedPdfSyncTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("etafaqna_app_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        File(context.filesDir, "encrypted_pdf_sync_queue").deleteRecursively()
    }

    @Test
    fun freeStagingIgnoresExistingUploadPreferenceAndRejectsEnabling() {
        AppSettingsRepository(context).setAutoSyncEncryptedPdfToStorage(true)
        val isolated = AppSettingsRepository(context, pdfCloudEnabled = false)
        assertFalse(isolated.settings.value.autoSyncEncryptedPdfToStorage)
        isolated.setAutoSyncEncryptedPdfToStorage(true)
        assertFalse(isolated.settings.value.autoSyncEncryptedPdfToStorage)
        assertTrue(AppSettingsRepository(context).settings.value.autoSyncEncryptedPdfToStorage)
    }

    @Test
    fun appSettingsRepository_persistsAutoSyncEncryptedPdfToggle() {
        val repo1 = AppSettingsRepository(context)
        assertFalse(repo1.settings.value.autoSyncEncryptedPdfToStorage)
        assertEquals(0L, repo1.settings.value.lastEncryptedPdfSyncAtMs)

        repo1.setAutoSyncEncryptedPdfToStorage(true)
        repo1.setLastEncryptedPdfSyncAtMs(1_733_050_000_000L)
        assertTrue(repo1.settings.value.autoSyncEncryptedPdfToStorage)
        assertEquals(1_733_050_000_000L, repo1.settings.value.lastEncryptedPdfSyncAtMs)

        val repo2 = AppSettingsRepository(context)
        assertTrue(repo2.settings.value.autoSyncEncryptedPdfToStorage)
        assertEquals(1_733_050_000_000L, repo2.settings.value.lastEncryptedPdfSyncAtMs)

        repo2.setAutoSyncEncryptedPdfToStorage(false)
        val repo3 = AppSettingsRepository(context)
        assertFalse(repo3.settings.value.autoSyncEncryptedPdfToStorage)
    }

    @Test
    fun pdfEncryptionHelper_encryptsWithDistinctIvs_decryptsAndRejectsTampering() {
        val rawKeyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val secretKey = SecretKeySpec(rawKeyBytes, "AES")
        val plainPdf = "%PDF-1.4\n1 0 obj\n<< /Title (Etafaqna Contract) >>\nendobj\n%%EOF"
            .toByteArray(Charsets.UTF_8)

        val enc1 = PdfEncryptionHelper.encryptPdfBytes(plainPdf, secretKey)
        val enc2 = PdfEncryptionHelper.encryptPdfBytes(plainPdf, secretKey)

        assertTrue(PdfEncryptionHelper.isEncryptedEnvelope(enc1))
        assertTrue(PdfEncryptionHelper.isEncryptedEnvelope(enc2))
        assertFalse(enc1.contentEquals(plainPdf))
        assertNotEquals(enc1.toList(), enc2.toList())

        val decrypted = PdfEncryptionHelper.decryptPdfBytes(enc1, secretKey)
        assertArrayEquals(plainPdf, decrypted)

        // Tamper a byte inside ciphertext/tag region and confirm GCM authentication fails
        val tampered = enc1.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        var badTagThrown = false
        try {
            PdfEncryptionHelper.decryptPdfBytes(tampered, secretKey)
        } catch (_: AEADBadTagException) {
            badTagThrown = true
        }
        assertTrue("Expected AEADBadTagException when encrypted payload is tampered", badTagThrown)
    }

    @Test
    fun encryptedPdfSyncManager_respectsToggleAndUploadsEncryptedPayload() = runTest {
        val settingsRepo = AppSettingsRepository(context)
        val capturedPayloads = mutableListOf<ByteArray>()
        val capturedRecords = mutableListOf<EncryptedPdfSyncRecord>()
        var failNextUpload = false

        val fakeUploader = object : EncryptedPdfCloudUploader {
            override fun currentUserId(): String = "uid_test_123"
            override suspend fun uploadEncryptedPdf(
                uid: String,
                record: EncryptedPdfSyncRecord,
                encryptedFile: File
            ): Result<CloudUploadResult> {
                if (failNextUpload) {
                    return Result.failure(IllegalStateException("Storage temporarily unavailable"))
                }
                val bytes = encryptedFile.readBytes()
                capturedPayloads.add(bytes)
                capturedRecords.add(record)
                return Result.success(
                    CloudUploadResult(
                        storagePath = "encrypted_pdfs/$uid/${record.scope}/${record.recordId}.pdf.enc",
                        uploadedAtMs = 1_733_060_000_000L
                    )
                )
            }
        }

        val syncManager = EncryptedPdfSyncManager(
            context = context,
            settingsRepository = settingsRepo,
            networkMonitor = null,
            uploader = fakeUploader
        )

        val samplePdf = "%PDF-1.4\n%Sample Agreement PDF Content\n%%EOF".toByteArray(Charsets.UTF_8)

        // 1. Toggle OFF: auto-sync must not encrypt/upload to cloud storage
        settingsRepo.setAutoSyncEncryptedPdfToStorage(false)
        val queuedWhenOff = syncManager.enqueueAndMaybeSyncPdfBytes(
            pdfBytes = samplePdf,
            fileName = "contract_off.pdf",
            scopeTag = "contracts",
            parentId = "contract_1"
        )
        assertFalse(queuedWhenOff)
        assertTrue(capturedPayloads.isEmpty())
        assertEquals(0, syncManager.status.value.syncedCount)

        // 2. Toggle ON with transient upload failure -> stays queued locally in encrypted form
        settingsRepo.setAutoSyncEncryptedPdfToStorage(true)
        failNextUpload = true
        val queuedWithFailure = syncManager.enqueueAndMaybeSyncPdfBytes(
            pdfBytes = samplePdf,
            fileName = "contract_retry.pdf",
            scopeTag = "contracts",
            parentId = "contract_2"
        )
        assertTrue(queuedWithFailure)
        assertEquals(1, syncManager.status.value.pendingCount)
        assertEquals(0, syncManager.status.value.syncedCount)
        assertTrue(capturedPayloads.isEmpty())

        // 3. Retry succeeds -> encrypted file uploaded & decryptable back to original PDF bytes
        failNextUpload = false
        val syncedCount = syncManager.syncPendingNow()
        assertEquals(1, syncedCount)
        assertEquals(0, syncManager.status.value.pendingCount)
        assertEquals(1, syncManager.status.value.syncedCount)
        assertEquals(1, capturedPayloads.size)
        assertEquals(1_733_060_000_000L, settingsRepo.settings.value.lastEncryptedPdfSyncAtMs)

        val uploadedCipherBytes = capturedPayloads.single()
        assertTrue(PdfEncryptionHelper.isEncryptedEnvelope(uploadedCipherBytes))
        val roundTripPlain = PdfEncryptionHelper.decryptPdfBytes(uploadedCipherBytes, context)
        assertArrayEquals(samplePdf, roundTripPlain)
    }
}
