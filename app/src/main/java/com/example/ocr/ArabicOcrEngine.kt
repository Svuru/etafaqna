package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Offline Arabic OCR engine backed by Tesseract4Android and bundled `assets/tessdata/ara.traineddata`.
 * Zero cloud calls, zero telemetry, safe against missing native libraries in JVM/Robolectric tests.
 */
object ArabicOcrEngine {

    private const val TAG = "ArabicOcrEngine"
    private const val TESS_ROOT_DIR = "tesseract"
    private const val TESSDATA_DIR = "tessdata"
    private const val ASSET_TRAINEDDATA = "tessdata/ara.traineddata"
    private const val DEST_TRAINEDDATA = "ara.traineddata"
    private const val MAX_EXTRACTED_CHARS = 18_000

    private val initMutex = Mutex()
    private val ocrMutex = Mutex()

    @Volatile
    private var preparedRootPath: String? = null

    fun containsArabicLetters(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return text.any { ch -> ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' }
    }

    suspend fun ensureTrainedDataPrepared(context: Context): File? = withContext(Dispatchers.IO) {
        initMutex.withLock {
            runCatching {
                val rootDir = File(context.filesDir, TESS_ROOT_DIR)
                val tessDataDir = File(rootDir, TESSDATA_DIR)
                if (!tessDataDir.exists()) {
                    tessDataDir.mkdirs()
                }
                val targetFile = File(tessDataDir, DEST_TRAINEDDATA)
                val expectedLength = runCatching {
                    context.assets.openFd(ASSET_TRAINEDDATA).use { it.length }
                }.getOrDefault(-1L)

                val needsCopy = !targetFile.exists() ||
                    targetFile.length() == 0L ||
                    (expectedLength > 0L && targetFile.length() != expectedLength)

                if (needsCopy) {
                    val tempFile = File(tessDataDir, "$DEST_TRAINEDDATA.tmp")
                    context.assets.open(ASSET_TRAINEDDATA).use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    }
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    check(tempFile.renameTo(targetFile)) {
                        "Failed to rename staged ara.traineddata"
                    }
                }
                preparedRootPath = rootDir.absolutePath
                rootDir
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Unable to prepare bundled ara.traineddata", err)
            }.getOrNull()
        }
    }

    suspend fun extractArabicText(context: Context, bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        val dataRoot = ensureTrainedDataPrepared(context.applicationContext) ?: return@withContext null
        ocrMutex.withLock {
            var tessApi: TessBaseAPI? = null
            try {
                tessApi = TessBaseAPI()
                val initialized = tessApi.init(dataRoot.absolutePath, "ara")
                if (!initialized) {
                    Log.w(TAG, "TessBaseAPI.init failed for Arabic traineddata")
                    return@withLock null
                }
                tessApi.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                tessApi.setImage(bitmap)
                val raw = tessApi.utF8Text.orEmpty()
                raw.replace(Regex("[ \\t]+"), " ")
                    .replace(Regex("\\n{3,}"), "\n\n")
                    .trim()
                    .takeIf { it.isNotBlank() }
                    ?.take(MAX_EXTRACTED_CHARS)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Gracefully degrade when native libtesseract/liblept is unavailable (e.g., JVM/Robolectric tests)
                Log.w(TAG, "Arabic OCR skipped or failed: ${t.javaClass.simpleName}: ${t.message}")
                null
            } finally {
                runCatching { tessApi?.recycle() }
            }
        }
    }

    fun mergeLatinAndArabicOcr(latinText: String?, arabicText: String?): String? {
        val cleanLatin = latinText?.trim()?.takeIf { it.isNotBlank() }
        val cleanArabic = arabicText?.trim()?.takeIf { it.isNotBlank() }
        if (cleanArabic == null) return cleanLatin
        if (cleanLatin == null) return cleanArabic

        val seenNormalized = LinkedHashSet<String>()
        val mergedLines = mutableListOf<String>()

        fun addLines(source: String) {
            source.lines().forEach { line ->
                val trimmed = line.replace(Regex("[ \\t]+"), " ").trim()
                if (trimmed.isNotBlank()) {
                    val key = trimmed.lowercase().replace(Regex("\\s+"), " ")
                    if (seenNormalized.add(key)) {
                        mergedLines += trimmed
                    }
                }
            }
        }

        // Put Arabic Tesseract lines first if it contains Arabic letters, followed by unique Latin/numeric lines
        if (containsArabicLetters(cleanArabic)) {
            addLines(cleanArabic)
            addLines(cleanLatin)
        } else {
            addLines(cleanLatin)
            addLines(cleanArabic)
        }

        return mergedLines.joinToString("\n")
            .trim()
            .takeIf { it.isNotBlank() }
            ?.take(MAX_EXTRACTED_CHARS)
    }
}
