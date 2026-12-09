package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DocumentEnhancementFilter(val label: String) {
    ENHANCED("تحسين ذكي"),
    SCAN_BW("أبيض وأسود"),
    VIVID_COLOR("ألوان زاهية"),
    ORIGINAL("الأصل")
}

enum class DocumentAspectPreset(val label: String, val ratio: Float?) {
    FREE("حر", null),
    CONTRACT_A4("عقد A4", 0.71f),
    ID_CARD("بطاقة هوية", 1.586f)
}

data class NormalizedCropRect(
    val left: Float = 0.08f,
    val top: Float = 0.10f,
    val right: Float = 0.92f,
    val bottom: Float = 0.90f
) {
    fun clamped(): NormalizedCropRect {
        val minSpan = 0.16f
        val l = left.coerceIn(0f, 1f - minSpan)
        val t = top.coerceIn(0f, 1f - minSpan)
        val r = right.coerceIn(l + minSpan, 1f)
        val b = bottom.coerceIn(t + minSpan, 1f)
        return NormalizedCropRect(l, t, r, b)
    }

    companion object {
        fun centeredForAspect(
            imageWidth: Int,
            imageHeight: Int,
            targetAspect: Float?
        ): NormalizedCropRect {
            if (targetAspect == null || imageWidth <= 0 || imageHeight <= 0) {
                return NormalizedCropRect(0.06f, 0.06f, 0.94f, 0.94f)
            }
            val imgAspect = imageWidth.toFloat() / imageHeight.toFloat()
            val wFraction: Float
            val hFraction: Float
            if (targetAspect >= imgAspect) {
                wFraction = 0.88f
                hFraction = (wFraction * imgAspect / targetAspect).coerceIn(0.22f, 0.90f)
            } else {
                hFraction = 0.88f
                wFraction = (hFraction * targetAspect / imgAspect).coerceIn(0.22f, 0.90f)
            }
            val left = (1f - wFraction) / 2f
            val top = (1f - hFraction) / 2f
            return NormalizedCropRect(
                left = left,
                top = top,
                right = left + wFraction,
                bottom = top + hFraction
            ).clamped()
        }
    }
}

data class AutoCropDetection(
    val cropRect: NormalizedCropRect,
    val detectedByEdges: Boolean,
    val confidence: Float
)

object DocumentImageProcessor {

    fun loadUprightBitmapFromFile(file: File, maxDimension: Int = 1800): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            applyExifOrientation(raw, orientation)
        }.getOrNull()
    }

    fun loadUprightBitmapFromUri(context: Context, uri: Uri, maxDimension: Int = 1800): Bitmap? {
        return runCatching {
            val resolver = context.contentResolver
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            val orientation = runCatching {
                bytes.inputStream().use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            applyExifOrientation(raw, orientation)
        }.getOrNull()
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxActual = maxOf(width, height)
        if (maxActual > maxDim) {
            while (maxActual / (inSampleSize * 2) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    fun rotateBitmap90(source: Bitmap): Bitmap {
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Automatically detects the rectangular bounds of a document, contract sheet, or ID card
     * against its surrounding surface using border background estimation, contrast saliency,
     * and Sobel edge energy projection.
     */
    fun detectDocumentBounds(
        source: Bitmap,
        targetAspectHint: Float? = null
    ): AutoCropDetection {
        val fallback = NormalizedCropRect.centeredForAspect(
            source.width,
            source.height,
            targetAspectHint
        )
        if (source.width < 24 || source.height < 24) {
            return AutoCropDetection(fallback, detectedByEdges = false, confidence = 0f)
        }

        val maxAnalysisDim = 220
        val scale = minOf(
            maxAnalysisDim.toFloat() / source.width.toFloat(),
            maxAnalysisDim.toFloat() / source.height.toFloat(),
            1f
        )
        val w = (source.width * scale).roundToInt().coerceAtLeast(24)
        val h = (source.height * scale).roundToInt().coerceAtLeast(24)
        val small = if (w == source.width && h == source.height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, w, h, true)
        }

        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        val luma = FloatArray(w * h)
        val sat = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            sat[i] = (mx - mn).toFloat()
        }

        // Estimate background signature from a thin outer frame (top/bottom/left/right 5% border)
        val marginX = max(2, (w * 0.05f).roundToInt())
        val marginY = max(2, (h * 0.05f).roundToInt())
        var bgLumaSum = 0f
        var bgSatSum = 0f
        var bgCount = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (x < marginX || x >= w - marginX || y < marginY || y >= h - marginY) {
                    val idx = y * w + x
                    bgLumaSum += luma[idx]
                    bgSatSum += sat[idx]
                    bgCount++
                }
            }
        }
        val bgLuma = if (bgCount > 0) bgLumaSum / bgCount else 128f
        val bgSat = if (bgCount > 0) bgSatSum / bgCount else 20f

        // Compute edge magnitude + background separation map
        val fgScore = FloatArray(w * h)
        var maxScore = 0f
        var scoreSum = 0f
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)] -
                    2f * luma[y * w + (x - 1)] + 2f * luma[y * w + (x + 1)] -
                    luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)]
                val gy = -luma[(y - 1) * w + (x - 1)] - 2f * luma[(y - 1) * w + x] -
                    luma[(y - 1) * w + (x + 1)] + luma[(y + 1) * w + (x - 1)] +
                    2f * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)]
                val edge = (abs(gx) + abs(gy)) * 0.25f
                val bgContrast = abs(luma[idx] - bgLuma) + abs(sat[idx] - bgSat) * 0.45f
                val s = bgContrast + edge * 0.75f
                fgScore[idx] = s
                if (s > maxScore) maxScore = s
                scoreSum += s
            }
        }

        val meanScore = scoreSum / ((w - 2) * (h - 2)).coerceAtLeast(1)
        if (maxScore < 26f || meanScore < 4f) {
            return AutoCropDetection(fallback, detectedByEdges = false, confidence = 0.15f)
        }

        val activeThreshold = (maxScore * 0.28f).coerceIn(22f, 52f)
        val colCounts = IntArray(w)
        val rowCounts = IntArray(h)
        var activePixels = 0

        for (y in 1 until h - 1) {
            var rCount = 0
            for (x in 1 until w - 1) {
                if (fgScore[y * w + x] >= activeThreshold) {
                    colCounts[x]++
                    rCount++
                    activePixels++
                }
            }
            rowCounts[y] = rCount
        }

        val totalInterior = (w - 2) * (h - 2)
        val activeRatio = activePixels.toFloat() / totalInterior.coerceAtLeast(1)
        if (activeRatio < 0.05f || activeRatio > 0.94f) {
            return AutoCropDetection(fallback, detectedByEdges = false, confidence = 0.25f)
        }

        val minColHits = max(3, (h * 0.08f).roundToInt())
        val minRowHits = max(3, (w * 0.08f).roundToInt())

        var leftX = 1
        while (leftX < w - 2 && colCounts[leftX] < minColHits) leftX++
        var rightX = w - 2
        while (rightX > leftX + 2 && colCounts[rightX] < minColHits) rightX--

        var topY = 1
        while (topY < h - 2 && rowCounts[topY] < minRowHits) topY++
        var bottomY = h - 2
        while (bottomY > topY + 2 && rowCounts[bottomY] < minRowHits) bottomY--

        val spanW = (rightX - leftX).toFloat() / w.toFloat()
        val spanH = (bottomY - topY).toFloat() / h.toFloat()

        // Sanity bounds: detected sheet must be at least 20% in both axes
        if (spanW < 0.20f || spanH < 0.20f) {
            return AutoCropDetection(fallback, detectedByEdges = false, confidence = 0.2f)
        }

        // Add subtle 1.5% breathing margin around detected edge so borders/text aren't clipped
        val pad = 0.015f
        val detected = NormalizedCropRect(
            left = (leftX.toFloat() / w.toFloat() - pad).coerceIn(0f, 0.80f),
            top = (topY.toFloat() / h.toFloat() - pad).coerceIn(0f, 0.80f),
            right = (rightX.toFloat() / w.toFloat() + pad).coerceIn(0.20f, 1f),
            bottom = (bottomY.toFloat() / h.toFloat() + pad).coerceIn(0.20f, 1f)
        ).clamped()

        val areaFraction = (detected.right - detected.left) * (detected.bottom - detected.top)
        val croppedFromFrame = detected.left > 0.03f || detected.top > 0.03f ||
            detected.right < 0.97f || detected.bottom < 0.97f
        val confidence = ((meanScore / 45f).coerceIn(0.45f, 0.95f) *
            if (areaFraction in 0.14f..0.90f) 1f else 0.75f).coerceIn(0f, 1f)

        return AutoCropDetection(
            cropRect = detected,
            detectedByEdges = croppedFromFrame && confidence >= 0.45f,
            confidence = confidence
        )
    }

    /**
     * Lightweight real-time CameraX frame analyzer helper for Y-plane luminance frames.
     * Returns true when a high-contrast framed document or card appears centered in view.
     */
    fun isDocumentFramedInLumaPlane(
        lumaBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int
    ): Boolean {
        if (width < 32 || height < 32 || lumaBytes.isEmpty()) return false
        val stepX = max(1, width / 64)
        val stepY = max(1, height / 64)

        var borderSum = 0L
        var borderCount = 0
        var centerSum = 0L
        var centerCount = 0
        var edgeTransitions = 0
        var prevLuma = -1

        val xMin = (width * 0.18f).roundToInt()
        val xMax = (width * 0.82f).roundToInt()
        val yMin = (height * 0.18f).roundToInt()
        val yMax = (height * 0.82f).roundToInt()

        var y = 0
        while (y < height) {
            val rowOffset = y * rowStride
            var x = 0
            while (x < width) {
                val idx = rowOffset + x
                if (idx < lumaBytes.size) {
                    val v = lumaBytes[idx].toInt() and 0xFF
                    if (x in xMin..xMax && y in yMin..yMax) {
                        centerSum += v
                        centerCount++
                        if (prevLuma >= 0 && abs(v - prevLuma) > 22) {
                            edgeTransitions++
                        }
                        prevLuma = v
                    } else {
                        borderSum += v
                        borderCount++
                    }
                }
                x += stepX
            }
            prevLuma = -1
            y += stepY
        }

        if (centerCount == 0 || borderCount == 0) return false
        val centerAvg = centerSum.toFloat() / centerCount
        val borderAvg = borderSum.toFloat() / borderCount
        val lumaSeparation = abs(centerAvg - borderAvg)
        val edgeDensity = edgeTransitions.toFloat() / centerCount.toFloat()
        return lumaSeparation >= 18f || edgeDensity >= 0.12f
    }

    fun cropBitmap(source: Bitmap, cropRect: NormalizedCropRect): Bitmap {
        val clamped = cropRect.clamped()
        val x = (clamped.left * source.width).roundToInt().coerceIn(0, (source.width - 2).coerceAtLeast(0))
        val y = (clamped.top * source.height).roundToInt().coerceIn(0, (source.height - 2).coerceAtLeast(0))
        val w = ((clamped.right - clamped.left) * source.width).roundToInt()
            .coerceIn(1, source.width - x)
        val h = ((clamped.bottom - clamped.top) * source.height).roundToInt()
            .coerceIn(1, source.height - y)
        return Bitmap.createBitmap(source, x, y, w, h)
    }

    fun applyDocumentEnhancement(
        source: Bitmap,
        filter: DocumentEnhancementFilter,
        brightnessOffset: Float = 0f
    ): Bitmap {
        if (filter == DocumentEnhancementFilter.ORIGINAL && brightnessOffset == 0f) {
            return source
        }
        val normalizedSource = when (filter) {
            DocumentEnhancementFilter.ENHANCED,
            DocumentEnhancementFilter.SCAN_BW -> normalizeDocumentIllumination(source, filter)
            else -> source
        }

        val out = Bitmap.createBitmap(
            normalizedSource.width.coerceAtLeast(1),
            normalizedSource.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val matrix = ColorMatrix()
        when (filter) {
            DocumentEnhancementFilter.ORIGINAL -> Unit

            DocumentEnhancementFilter.ENHANCED -> {
                // Balanced text contrast & gentle color preservation for contracts and seals
                val contrast = 1.24f
                val translate = ((-0.5f * contrast + 0.5f) * 255f) + 8f
                matrix.set(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }

            DocumentEnhancementFilter.SCAN_BW -> {
                // Crisp monochrome archival document scan
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val contrast = 1.62f
                val translate = ((-0.5f * contrast + 0.5f) * 255f) + 16f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(gray)
                matrix.postConcat(contrastMatrix)
            }

            DocumentEnhancementFilter.VIVID_COLOR -> {
                // Ideal for IDs and official colored stamps
                val sat = ColorMatrix().apply { setSaturation(1.28f) }
                val contrast = 1.22f
                val translate = ((-0.5f * contrast + 0.5f) * 255f) + 8f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(sat)
                matrix.postConcat(contrastMatrix)
            }
        }

        if (brightnessOffset != 0f) {
            val b = brightnessOffset.coerceIn(-80f, 80f)
            matrix.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, b,
                        0f, 1f, 0f, 0f, b,
                        0f, 0f, 1f, 0f, b,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(normalizedSource, 0f, 0f, paint)
        return out
    }

    /**
     * Suppresses uneven shadows / yellow cast across paper backgrounds by estimating
     * local peak white illumination on a coarse grid and dividing out low-frequency shading.
     */
    private fun normalizeDocumentIllumination(
        source: Bitmap,
        filter: DocumentEnhancementFilter
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return source

        val gridW = 16
        val gridH = 16
        val bgThumb = Bitmap.createScaledBitmap(source, gridW, gridH, true)
        val bgSmallPixels = IntArray(gridW * gridH)
        bgThumb.getPixels(bgSmallPixels, 0, gridW, 0, 0, gridW, gridH)

        // Brighten coarse grid using local 3x3 max-channel estimate so ink doesn't darken background
        val dilated = IntArray(gridW * gridH)
        for (gy in 0 until gridH) {
            for (gx in 0 until gridW) {
                var maxR = 160
                var maxG = 160
                var maxB = 160
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val ny = (gy + dy).coerceIn(0, gridH - 1)
                        val nx = (gx + dx).coerceIn(0, gridW - 1)
                        val c = bgSmallPixels[ny * gridW + nx]
                        maxR = max(maxR, (c shr 16) and 0xFF)
                        maxG = max(maxG, (c shr 8) and 0xFF)
                        maxB = max(maxB, c and 0xFF)
                    }
                }
                dilated[gy * gridW + gx] = (0xFF shl 24) or (maxR shl 16) or (maxG shl 8) or maxB
            }
        }
        val dilatedThumb = Bitmap.createBitmap(dilated, gridW, gridH, Bitmap.Config.ARGB_8888)
        val bgFull = Bitmap.createScaledBitmap(dilatedThumb, w, h, true)

        val srcPixels = IntArray(w * h)
        val bgPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        bgFull.getPixels(bgPixels, 0, w, 0, 0, w, h)

        val outPixels = IntArray(w * h)
        val gainStrength = if (filter == DocumentEnhancementFilter.SCAN_BW) 0.92f else 0.72f
        for (i in srcPixels.indices) {
            val sc = srcPixels[i]
            val bc = bgPixels[i]
            val sr = (sc shr 16) and 0xFF
            val sg = (sc shr 8) and 0xFF
            val sb = sc and 0xFF
            val br = ((bc shr 16) and 0xFF).coerceAtLeast(120)
            val bg = ((bc shr 8) and 0xFF).coerceAtLeast(120)
            val bb = (bc and 0xFF).coerceAtLeast(120)

            val nr = ((sr * 248f / br) * gainStrength + sr * (1f - gainStrength))
                .roundToInt().coerceIn(0, 255)
            val ng = ((sg * 248f / bg) * gainStrength + sg * (1f - gainStrength))
                .roundToInt().coerceIn(0, 255)
            val nb = ((sb * 248f / bb) * gainStrength + sb * (1f - gainStrength))
                .roundToInt().coerceIn(0, 255)

            outPixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }

        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun autoCropAndEnhance(
        source: Bitmap,
        targetAspectHint: Float? = null,
        filter: DocumentEnhancementFilter = DocumentEnhancementFilter.ENHANCED,
        brightnessOffset: Float = 0f
    ): Pair<AutoCropDetection, Bitmap> {
        val detection = detectDocumentBounds(source, targetAspectHint)
        val cropped = cropBitmap(source, detection.cropRect)
        val enhanced = applyDocumentEnhancement(cropped, filter, brightnessOffset)
        return detection to enhanced
    }

    fun buildProcessedAttachment(
        bitmap: Bitmap,
        fileName: String,
        mimeType: String = "image/jpeg"
    ): ProcessedAttachment {
        val maxFullDim = 1280
        val fullScale = minOf(
            maxFullDim.toFloat() / bitmap.width.coerceAtLeast(1),
            maxFullDim.toFloat() / bitmap.height.coerceAtLeast(1),
            1f
        )
        val fullBitmap = if (fullScale < 1f) {
            val m = Matrix().apply { postScale(fullScale, fullScale) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        } else {
            bitmap
        }

        val fullBytes = ByteArrayOutputStream().use { out ->
            fullBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray()
        }
        val sha256 = CryptoAndPdfUtils.sha256Hex(fullBytes)

        val previewMaxDim = 760
        val previewScale = minOf(
            previewMaxDim.toFloat() / fullBitmap.width.coerceAtLeast(1),
            previewMaxDim.toFloat() / fullBitmap.height.coerceAtLeast(1),
            1f
        )
        val previewBitmap = if (previewScale < 1f) {
            val m = Matrix().apply { postScale(previewScale, previewScale) }
            Bitmap.createBitmap(fullBitmap, 0, 0, fullBitmap.width, fullBitmap.height, m, true)
        } else {
            fullBitmap
        }

        var quality = 78
        var jpegBytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            previewBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            jpegBytes = out.toByteArray()
            quality -= 10
        } while (jpegBytes.size > 60_000 && quality >= 30)

        val previewBase64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            .takeIf { it.length <= 115_000 }

        return ProcessedAttachment(
            fileName = fileName.take(110),
            mimeType = mimeType.take(60),
            sizeBytes = fullBytes.size.toLong().coerceAtLeast(1L),
            sha256Hash = sha256,
            previewBase64 = previewBase64
        )
    }
}
