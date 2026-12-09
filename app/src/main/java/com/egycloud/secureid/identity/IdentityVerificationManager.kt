package com.egycloud.secureid.identity

import android.graphics.Bitmap
import android.graphics.Color
import com.egycloud.secureid.model.IdDocumentType
import com.egycloud.secureid.model.IdentityQualityEvaluation
import com.egycloud.secureid.model.IdentityReviewStatus
import com.egycloud.secureid.model.IdentityValidationResult
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Pure on-device identity inspection helper:
 * - Zero 3rd-party AI uploads of PII / IDs / selfies
 * - Validates document formatting (including 14-digit Egyptian National ID), expiry,
 *   quality (resolution, brightness, glare, sharpness), duplicate document digests,
 *   and suspicious indicators.
 * - Produces honest local review statuses; NEVER claims government KYC verification or QES.
 */
class IdentityVerificationManager(
    private val todayProvider: () -> LocalDate = { LocalDate.now() }
) {

    companion object {
        private val EGYPT_GOVERNORATES = setOf(
            "01", "02", "03", "04", "11", "12", "13", "14", "15", "16", "17", "18", "19",
            "21", "22", "23", "24", "25", "26", "27", "28", "29", "31", "32", "33", "34",
            "35", "88"
        )
        private val PASSPORT_REGEX = Regex("^[A-Z0-9]{6,12}$")
        private val GENERIC_ID_REGEX = Regex("^[A-Z0-9-]{5,24}$")
        private val DATE_CANDIDATE_REGEX = Regex("""\b(20\d{2})[-/](0[1-9]|1[0-2])[-/](0[1-9]|[12]\d|3[01])\b""")
        private val DMY_CANDIDATE_REGEX = Regex("""\b(0[1-9]|[12]\d|3[01])[-/](0[1-9]|1[0-2])[-/](20\d{2})\b""")
    }

    fun evaluateBitmapQuality(bitmap: Bitmap): IdentityQualityEvaluation {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 480 || height < 320) {
            return IdentityQualityEvaluation(
                acceptable = false,
                widthPx = width,
                heightPx = height,
                meanLuminance = 0.0,
                glareRatio = 0.0,
                sharpnessScore = 0.0,
                failureReasonAr = "دقة الصورة منخفضة (${width}x${height}). التقط صورة أوضح وأقرب للمستند."
            )
        }

        // Sub-sample up to 160x120 for fast local luminance, glare, and Laplacian-gradient sharpness
        val stepX = (width / 160).coerceAtLeast(1)
        val stepY = (height / 120).coerceAtLeast(1)
        var sumLum = 0.0
        var glareCount = 0
        var totalSamples = 0
        var gradientSum = 0.0
        var prevLum = -1.0

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val pixel = bitmap.getPixel(x, y)
                val lum = 0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)
                sumLum += lum
                if (lum >= 247.0) glareCount++
                if (prevLum >= 0.0) {
                    gradientSum += abs(lum - prevLum)
                }
                prevLum = lum
                totalSamples++
                x += stepX
            }
            prevLum = -1.0
            y += stepY
        }

        val meanLum = if (totalSamples > 0) sumLum / totalSamples else 0.0
        val glareRatio = if (totalSamples > 0) glareCount.toDouble() / totalSamples else 0.0
        val sharpness = if (totalSamples > 1) gradientSum / (totalSamples - 1) else 0.0

        val failureReason = when {
            meanLum < 42.0 -> "الإضاءة منخفضة جدًا — التقط الصورة في مكان أوضح."
            meanLum > 235.0 || glareRatio > 0.28 -> "يوجد انعكاس ضوئي قوي على المستند — غيّر الزاوية لتقليل الوهج."
            sharpness < 3.5 -> "الصورة مهتزة أو غير واضحة — ثبّت الكاميرا وأعد الالتقاط."
            else -> null
        }

        return IdentityQualityEvaluation(
            acceptable = failureReason == null,
            widthPx = width,
            heightPx = height,
            meanLuminance = meanLum,
            glareRatio = glareRatio,
            sharpnessScore = sharpness,
            failureReasonAr = failureReason
        )
    }

    fun validateIdentityDocument(
        docType: IdDocumentType,
        ocrText: String,
        manualIdNumberInput: String,
        faceMatched: Boolean,
        quality: IdentityQualityEvaluation?,
        knownExistingDigests: Set<String> = emptySet(),
        selfDigestToIgnore: String? = null
    ): IdentityValidationResult {
        val arabicToLatin = normalizeDigits(ocrText + " " + manualIdNumberInput)
        val suspicious = mutableListOf<String>()

        if (quality != null && !quality.acceptable) {
            suspicious += quality.failureReasonAr ?: "جودة الصورة غير كافية"
        }

        val extractedDob: String?
        val normalizedNumber: String?
        when (docType) {
            IdDocumentType.EGYPT_NATIONAL_ID -> {
                val fourteenDigits = Regex("""\b([23]\d{13})\b""").find(arabicToLatin)?.groupValues?.get(1)
                    ?: manualIdNumberInput.let(::normalizeDigits).filter { it.isDigit() }.takeIf { it.length == 14 }
                normalizedNumber = fourteenDigits
                val parsed = fourteenDigits?.let(::parseEgyptNationalId)
                if (fourteenDigits == null || parsed == null) {
                    suspicious += "لم يتم التحقق من رقم قومي مصري صحيح مكوّن من 14 رقمًا."
                    extractedDob = null
                } else {
                    extractedDob = parsed.dobIso
                }
            }
            IdDocumentType.PASSPORT -> {
                val candidate = manualIdNumberInput.trim().uppercase().ifBlank {
                    Regex("""\b([A-Z]\d{7,9}|[A-Z0-9]{7,10})\b""").find(arabicToLatin.uppercase())?.groupValues?.get(1)
                }
                normalizedNumber = candidate?.takeIf { PASSPORT_REGEX.matches(it) }
                if (normalizedNumber == null) {
                    suspicious += "رقم جواز السفر غير واضح أو غير صالح."
                }
                extractedDob = null
            }
            IdDocumentType.OTHER_ID -> {
                val candidate = manualIdNumberInput.trim().uppercase().ifBlank {
                    Regex("""\b([A-Z0-9-]{6,20})\b""").find(arabicToLatin.uppercase())?.groupValues?.get(1)
                }
                normalizedNumber = candidate?.takeIf { GENERIC_ID_REGEX.matches(it) }
                if (normalizedNumber == null) {
                    suspicious += "تعذر استخراج رقم الوثيقة التعريفية."
                }
                extractedDob = null
            }
        }

        val extractedExpiry = extractLatestFutureOrExpiryDate(arabicToLatin)
        val today = todayProvider()
        val isExpired = extractedExpiry?.let { exp ->
            runCatching { LocalDate.parse(exp).isBefore(today) }.getOrDefault(false)
        } ?: false
        if (isExpired) {
            suspicious += "تاريخ انتهاء الوثيقة ($extractedExpiry) منتهي الصلاحية."
        }

        val digest = normalizedNumber?.let { num ->
            computeDocumentDigest(docType, num)
        }
        val duplicateDigest = digest != null &&
            digest != selfDigestToIgnore &&
            digest in knownExistingDigests
        if (duplicateDigest) {
            suspicious += "تم رصد تطابق لبصمة هذه الوثيقة مع فحص سابق — يتطلب مراجعة يدوية."
        }

        val masked = normalizedNumber?.let(::maskDocumentNumber)
        val recommended = when {
            isExpired -> IdentityReviewStatus.REJECTED
            quality != null && !quality.acceptable -> IdentityReviewStatus.REJECTED
            duplicateDigest -> IdentityReviewStatus.PENDING_REVIEW
            normalizedNumber == null -> IdentityReviewStatus.PENDING_REVIEW
            faceMatched && suspicious.isEmpty() -> IdentityReviewStatus.VERIFIED_ID_SELFIE
            else -> IdentityReviewStatus.PENDING_REVIEW
        }

        val summary = when (recommended) {
            IdentityReviewStatus.VERIFIED_ID_SELFIE ->
                "اكتمل فحص الوثيقة والتقاط السيلفي محليًا على الجهاز (فحص تموضع الوجه فقط — لا يجري مطابقة بيومترية 1:1 ولا يمنع التزييف، وليس توثيقًا حكوميًا رسميًا)."
            IdentityReviewStatus.PENDING_REVIEW ->
                suspicious.firstOrNull() ?: "تم حفظ الفحص بانتظار استكمال المراجعة."
            IdentityReviewStatus.REJECTED ->
                suspicious.firstOrNull() ?: "تم رفض الفحص لعدم استيفاء معايير الجودة أو الصلاحية."
            else -> ""
        }

        return IdentityValidationResult(
            docType = docType,
            normalizedNumberMasked = masked,
            extractedDobIso = extractedDob,
            extractedExpiryIso = extractedExpiry,
            isExpired = isExpired,
            hasDuplicateDigest = duplicateDigest,
            suspiciousIndicators = suspicious,
            quality = quality,
            recommendedStatus = recommended,
            documentDigestHash = digest,
            summaryAr = summary
        )
    }

    data class EgyptNationalIdInfo(
        val dobIso: String,
        val governorateCode: String,
        val gender: String
    )

    fun parseEgyptNationalId(id14: String): EgyptNationalIdInfo? {
        if (id14.length != 14 || id14.any { !it.isDigit() }) return null
        val centuryDigit = id14[0]
        val centuryBase = when (centuryDigit) {
            '2' -> 1900
            '3' -> 2000
            else -> return null
        }
        val year = centuryBase + id14.substring(1, 3).toInt()
        val month = id14.substring(3, 5).toInt()
        val day = id14.substring(5, 7).toInt()
        val govCode = id14.substring(7, 9)
        if (govCode !in EGYPT_GOVERNORATES) return null
        val dob = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
        if (dob.isAfter(todayProvider())) return null
        val genderDigit = id14[12].digitToInt()
        val gender = if (genderDigit % 2 == 1) "MALE" else "FEMALE"
        return EgyptNationalIdInfo(
            dobIso = dob.format(DateTimeFormatter.ISO_LOCAL_DATE),
            governorateCode = govCode,
            gender = gender
        )
    }

    fun computeDocumentDigest(docType: IdDocumentType, cleanNumber: String): String {
        val raw = "EC-ID|${docType.wireValue}|${cleanNumber.trim().uppercase()}"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun maskDocumentNumber(number: String): String {
        val trimmed = number.trim()
        return if (trimmed.length <= 4) "****" else "${trimmed.take(2)}******${trimmed.takeLast(4)}"
    }

    private fun extractLatestFutureOrExpiryDate(text: String): String? {
        val parsed = mutableListOf<LocalDate>()
        DATE_CANDIDATE_REGEX.findAll(text).forEach { m ->
            runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()?.let { parsed.add(it) }
        }
        DMY_CANDIDATE_REGEX.findAll(text).forEach { m ->
            runCatching {
                LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
            }.getOrNull()?.let { parsed.add(it) }
        }
        // Heuristic: expiry dates are typically after 2015 and the latest date printed on IDs
        return parsed.filter { it.year >= 2015 }
            .maxOrNull()
            ?.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    fun normalizeDigits(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                else -> ch
            }
            out.append(mapped)
        }
        return out.toString()
    }
}
