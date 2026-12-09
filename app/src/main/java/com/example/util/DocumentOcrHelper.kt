package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.data.ContractType
import com.example.ocr.ArabicOcrEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class ExtractedExpiryDateCandidate(
    val isoDate: String,
    val sourceLine: String,
    val labelHint: String,
    val confidenceScore: Int,
    val isExplicitExpiry: Boolean
)

data class ExtractedContractMetadata(
    val suggestedTitle: String? = null,
    val suggestedType: ContractType? = null,
    val partyName: String? = null,
    val partyContact: String? = null,
    val dueDateIso: String? = null,
    val expiryDateIso: String? = null,
    val amountText: String? = null,
    val currencyHint: String? = null,
    val suggestedTermsSnippet: String? = null,
    val rawText: String = ""
) {
    val hasAnyField: Boolean
        get() = listOfNotNull(
            suggestedTitle,
            partyName,
            partyContact,
            dueDateIso,
            amountText
        ).isNotEmpty()

    fun buildSummaryArabic(): String {
        val parts = mutableListOf<String>()
        if (!suggestedTitle.isNullOrBlank()) parts += "العنوان"
        if (!partyName.isNullOrBlank()) parts += "اسم الطرف"
        if (!partyContact.isNullOrBlank()) parts += "التواصل"
        if (!amountText.isNullOrBlank()) {
            val suffix = currencyHint?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            parts += "المبلغ$suffix"
        }
        if (!dueDateIso.isNullOrBlank()) parts += "تاريخ الاستحقاق ($dueDateIso)"
        return if (parts.isEmpty()) {
            "تم مسح النص؛ يمكنك مراجعة البنود وإدخال البيانات يدويًا"
        } else {
            "تمت تعبئة تلقائية من المسح الضوئي: ${parts.joinToString(" · ")}"
        }
    }
}

object DocumentOcrHelper {

    private const val TAG = "DocumentOcrHelper"
    private const val MAX_EXTRACTED_CHARS = 18_000

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractTextFromBitmap(bitmap: Bitmap): String? = withContext(Dispatchers.Default) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()
            result.text
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
                .takeIf { it.isNotBlank() }
                ?.take(MAX_EXTRACTED_CHARS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "OCR bitmap extraction failed", e)
            null
        }
    }

    suspend fun extractTextFromBitmapWithArabic(context: Context, bitmap: Bitmap): String? {
        val latinText = extractTextFromBitmap(bitmap)
        val arabicText = ArabicOcrEngine.extractArabicText(context, bitmap)
        return ArabicOcrEngine.mergeLatinAndArabicOcr(latinText, arabicText)
            ?.take(MAX_EXTRACTED_CHARS)
    }

    suspend fun extractTextFromImageUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val image = InputImage.fromFilePath(context, uri)
            val latinText = runCatching {
                recognizer.process(image).await().text
                    .replace(Regex("[ \\t]+"), " ")
                    .replace(Regex("\\n{3,}"), "\n\n")
                    .trim()
                    .takeIf { it.isNotBlank() }
            }.getOrNull()

            val decodedBmp = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()

            val arabicText = if (decodedBmp != null) {
                try {
                    ArabicOcrEngine.extractArabicText(context, decodedBmp)
                } finally {
                    runCatching { if (!decodedBmp.isRecycled) decodedBmp.recycle() }
                }
            } else {
                null
            }

            ArabicOcrEngine.mergeLatinAndArabicOcr(latinText, arabicText)
                ?.take(MAX_EXTRACTED_CHARS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "OCR image URI extraction failed", e)
            null
        }
    }

    suspend fun extractTextFromPdfUri(
        context: Context,
        uri: Uri,
        maxPages: Int = 4
    ): String? = withContext(Dispatchers.IO) {
        val bitmaps = CryptoAndPdfUtils.renderPdfPagesToBitmaps(context, uri, maxPages)
        if (bitmaps.isEmpty()) return@withContext null
        try {
            val combined = StringBuilder()
            for (bmp in bitmaps) {
                val pageText = extractTextFromBitmapWithArabic(context, bmp)
                if (!pageText.isNullOrBlank()) {
                    if (combined.isNotEmpty()) combined.append('\n')
                    combined.append(pageText)
                }
                if (combined.length >= MAX_EXTRACTED_CHARS) break
            }
            combined.toString().trim().takeIf { it.isNotBlank() }?.take(MAX_EXTRACTED_CHARS)
        } finally {
            bitmaps.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
        }
    }

    suspend fun extractTextFromPreviewBase64(previewBase64: String?): String? {
        val bmp = CryptoAndPdfUtils.decodePreviewBitmap(previewBase64) ?: return null
        return try {
            extractTextFromBitmap(bmp)
        } finally {
            runCatching { if (!bmp.isRecycled) bmp.recycle() }
        }
    }

    suspend fun extractMetadataFromBitmap(bitmap: Bitmap, context: Context? = null): ExtractedContractMetadata {
        val raw = if (context != null) {
            extractTextFromBitmapWithArabic(context, bitmap).orEmpty()
        } else {
            extractTextFromBitmap(bitmap).orEmpty()
        }
        return parseContractMetadata(raw)
    }

    suspend fun extractMetadataFromImageUri(context: Context, uri: Uri): ExtractedContractMetadata {
        val raw = extractTextFromImageUri(context, uri).orEmpty()
        return parseContractMetadata(raw)
    }

    fun parseContractMetadata(rawText: String): ExtractedContractMetadata {
        if (rawText.isBlank()) return ExtractedContractMetadata(rawText = "")

        val normalizedText = normalizeDigits(rawText)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val lines = normalizedText.lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotBlank() }

        val contact = extractContact(normalizedText)
        val partyName = extractPartyName(lines, contact)
        val dueDateIso = extractBestDueDate(lines)
        val expiryCandidates = extractExpiryDatesFromLines(lines)
        val expiryDateIso = expiryCandidates.firstOrNull { it.isExplicitExpiry }?.isoDate ?: dueDateIso
        val (amountText, currencyHint) = extractBestAmount(lines)
        val suggestedType = detectContractType(normalizedText)
        val suggestedTitle = extractSuggestedTitle(lines, suggestedType)
        val termsSnippet = normalizedText
            .trim()
            .take(480)
            .takeIf { it.isNotBlank() }

        return ExtractedContractMetadata(
            suggestedTitle = suggestedTitle,
            suggestedType = suggestedType,
            partyName = partyName,
            partyContact = contact,
            dueDateIso = dueDateIso,
            expiryDateIso = expiryDateIso,
            amountText = amountText,
            currencyHint = currencyHint,
            suggestedTermsSnippet = termsSnippet,
            rawText = rawText.trim()
        )
    }

    fun extractExpiryDatesFromText(rawText: String?): List<ExtractedExpiryDateCandidate> {
        if (rawText.isNullOrBlank()) return emptyList()
        val normalizedText = normalizeDigits(rawText)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val lines = normalizedText.lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotBlank() }
        return extractExpiryDatesFromLines(lines)
    }

    fun buildSearchSnippet(text: String?, rawQuery: String, radius: Int = 36): String? {
        val source = text?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val query = rawQuery.trim()
        if (query.isBlank()) return null

        val idx = source.indexOf(query, ignoreCase = true)
        if (idx < 0) return null

        val normalized = source.replace('\n', ' ')
        val normIdx = normalized.indexOf(query, ignoreCase = true).coerceAtLeast(0)
        val start = (normIdx - radius).coerceAtLeast(0)
        val end = (normIdx + query.length + radius).coerceAtMost(normalized.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < normalized.length) "…" else ""
        return "$prefix${normalized.substring(start, end).trim()}$suffix"
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun extractContact(text: String): String? {
        val emailMatch = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").find(text)
        val phoneCandidates = Regex("(?:\\+|00)?\\d[\\d\\s\\-().]{7,16}\\d").findAll(text)
            .map { it.value.trim() }
            .filter { cand ->
                val digitsOnly = cand.filter { it.isDigit() }
                digitsOnly.length in 9..15 &&
                    !cand.contains('.') &&
                    !(cand.contains('/') || cand.count { it == '-' } >= 2 && digitsOnly.length == 8)
            }
            .toList()
        return phoneCandidates.firstOrNull() ?: emailMatch?.value
    }

    private fun extractPartyName(lines: List<String>, extractedContact: String?): String? {
        val priorityPrefixes = listOf(
            "الطرف الثاني", "اسم الطرف الثاني", "المشتري", "المستأجر", "المستفيد",
            "المدين", "المتعهد", "اسم العميل", "العميل", "السيد /", "السيدة /",
            "السيد/", "السيدة/", "السيد:", "الاسم:", "الاسم",
            "second party", "party b", "party 2", "counterparty", "client name",
            "customer name", "buyer", "tenant", "lessee", "borrower",
            "beneficiary", "payee", "recipient", "contractor", "client",
            "full name", "name", "attn", "to"
        )
        val fallbackPrefixes = listOf(
            "الطرف الأول", "اسم الطرف الأول", "المؤجر", "البائع",
            "first party", "party a", "party 1", "landlord", "lessor", "seller", "from"
        )

        fun cleanNameValue(raw: String): String? {
            var v = raw
                .replace(Regex("^[:\\-/|—]+\\s*"), "")
                .trim()
            extractedContact?.let { c ->
                if (v.contains(c)) v = v.replace(c, "").trim()
            }
            // Trim inline metadata suffixes if OCR merged columns onto one line
            v = v.split(Regex("\\s+(?:Date|Due|Amount|Total|Phone|Tel|Email|ID|National|التاريخ|المبلغ|هاتف|تليفون|الرقم القومي)\\b", RegexOption.IGNORE_CASE))
                .firstOrNull()
                .orEmpty()
                .trim(' ', ':', '-', '/', '|', ',', '،', '.')
            if (v.length < 2 || v.length > 64) return null
            if (v.all { it.isDigit() || it.isWhitespace() || it in "-/+." }) return null
            return v
        }

        for ((priorityGroup) in listOf(priorityPrefixes to true, fallbackPrefixes to false)) {
            for (line in lines) {
                val lower = line.lowercase()
                for (prefix in priorityGroup) {
                    val idx = lower.indexOf(prefix.lowercase())
                    if (idx >= 0) {
                        val after = line.substring(idx + prefix.length)
                        // Require separator (: / - or whitespace) right after the prefix
                        if (after.isNotBlank() && (after.first() in listOf(':', '/', '-', ' ', '\t', '—') || prefix.endsWith(":"))) {
                            cleanNameValue(after)?.let { return it }
                        }
                    }
                }
            }
        }

        // Handle "Between <Party A> and <Party B>" or "بين <الطرف الأول> و <الطرف الثاني>"
        val joined = lines.joinToString(" ")
        val betweenEn = Regex(
            "(?:between|made between)\\s+([A-Za-z][A-Za-z .'-]{2,40})\\s+(?:and|&)\\s+([A-Za-z][A-Za-z .'-]{2,40})",
            RegexOption.IGNORE_CASE
        ).find(joined)
        if (betweenEn != null) {
            cleanNameValue(betweenEn.groupValues[2])?.let { return it }
        }

        val mrMatch = Regex("\\b(?:Mr\\.|Mrs\\.|Ms\\.|Dr\\.)\\s+([A-Za-z][A-Za-z .'-]{2,40})").find(joined)
        if (mrMatch != null) {
            cleanNameValue(mrMatch.groupValues[1])?.let { return it }
        }

        return null
    }

    private data class ScoredDate(val iso: String, val score: Int)

    private data class ParsedDateMatch(val iso: String, val startIndex: Int)

    private fun extractExpiryDatesFromLines(lines: List<String>): List<ExtractedExpiryDateCandidate> {
        val candidates = mutableListOf<ExtractedExpiryDateCandidate>()

        val explicitExpiryKeywords = listOf(
            "expiry date", "expiration date", "expires on", "expires", "expiry", "expiration",
            "valid until", "valid thru", "valid through", "contract end", "lease end",
            "end date", "ends on", "termination date", "maturity date", "renewal date",
            "due date", "deadline",
            "تاريخ الانتهاء", "تاريخ انتهاء", "ينتهي في", "ينتهي بتاريخ", "تنتهي في",
            "نهاية العقد", "نهاية الإيجار", "ساري حتى", "سارية حتى", "صالح حتى",
            "صلاحية حتى", "تاريخ التجديد", "تجديد العقد", "موعد الانتهاء", "تاريخ الاستحقاق"
        )
        val secondaryKeywords = listOf("until", "to ", "حتى", "إلى", "الى", "date", "تاريخ")
        val negativeKeywords = listOf(
            "birth", "dob", "ميلاد", "تاريخ الميلاد",
            "issue date", "issued on", "تاريخ الإصدار", "حرر في", "start date", "تاريخ البدء"
        )

        lines.forEachIndexed { lineIdx, line ->
            val matches = findAllDatesInLine(line)
            if (matches.isEmpty()) return@forEachIndexed

            val lower = line.lowercase()
            val hasExplicitExpiry = explicitExpiryKeywords.any { lower.contains(it) }
            val hasSecondary = secondaryKeywords.any { lower.contains(it) }
            val hasNegative = negativeKeywords.any { lower.contains(it) } && !hasExplicitExpiry

            var baseScore = 15 + (lineIdx.coerceAtMost(20) / 4)
            if (hasExplicitExpiry) baseScore += 140
            else if (hasSecondary) baseScore += 40
            if (hasNegative) baseScore -= 80

            val labelHint = when {
                lower.contains("تاريخ الانتهاء") || lower.contains("انتهاء") ||
                    lower.contains("expiry") || lower.contains("expiration") || lower.contains("expires") ->
                    "تاريخ انتهاء مستخرج من المستند"
                lower.contains("ساري حتى") || lower.contains("valid until") || lower.contains("valid thru") ->
                    "نهاية سريان العقد"
                lower.contains("نهاية") || lower.contains("end date") || lower.contains("ends on") ->
                    "تاريخ نهاية المدة"
                lower.contains("تجديد") || lower.contains("renewal") ->
                    "تاريخ تجديد العقد"
                lower.contains("استحقاق") || lower.contains("due") || lower.contains("maturity") ->
                    "تاريخ الاستحقاق / الحلول"
                else -> "تاريخ مرصود في المستند (ML Kit)"
            }

            matches.forEachIndexed { matchIndex, dateMatch ->
                // On a two-date range line (e.g. "From 2026-01-01 to 2027-01-01"), favor the second (end) date
                val rangeBonus = if (matches.size >= 2 && matchIndex == matches.lastIndex) 25 else 0
                candidates += ExtractedExpiryDateCandidate(
                    isoDate = dateMatch.iso,
                    sourceLine = line.take(120),
                    labelHint = labelHint,
                    confidenceScore = baseScore + rangeBonus,
                    isExplicitExpiry = hasExplicitExpiry || (matches.size >= 2 && matchIndex == matches.lastIndex && hasSecondary)
                )
            }
        }

        return candidates
            .groupBy { it.isoDate }
            .values
            .map { group -> group.maxByOrNull { it.confidenceScore }!! }
            .sortedWith(
                compareByDescending<ExtractedExpiryDateCandidate> { it.confidenceScore }
                    .thenByDescending { it.isoDate }
            )
    }

    private fun findAllDatesInLine(line: String): List<ParsedDateMatch> {
        val matches = mutableListOf<ParsedDateMatch>()
        val isoRegex = Regex("\\b(20\\d{2}|19\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b")
        val dmyRegex = Regex("\\b(\\d{1,2})[-/.](\\d{1,2})[-/.]((?:20|19)?\\d{2})\\b")
        val enMonthRegex = Regex(
            "\\b(\\d{1,2})\\s+(jan|january|feb|february|mar|march|apr|april|may|jun|june|jul|july|aug|august|sep|sept|september|oct|october|nov|november|dec|december)\\s*,?\\s*((?:20|19)\\d{2})\\b",
            RegexOption.IGNORE_CASE
        )
        val enMonthFirstRegex = Regex(
            "\\b(jan|january|feb|february|mar|march|apr|april|may|jun|june|jul|july|aug|august|sep|sept|september|oct|october|nov|november|dec|december)\\s+(\\d{1,2})\\s*,?\\s*((?:20|19)\\d{2})\\b",
            RegexOption.IGNORE_CASE
        )
        val arMonthRegex = Regex(
            "(\\d{1,2})\\s+(يناير|فبراير|مارس|أبريل|ابريل|مايو|يونيو|يونية|يوليو|يولية|أغسطس|اغسطس|سبتمبر|أكتوبر|اكتوبر|نوفمبر|ديسمبر)\\s+((?:20|19)\\d{2})"
        )

        fun tryBuildDate(yearRaw: Int, monthRaw: Int, dayRaw: Int): String? {
            val year = if (yearRaw < 100) 2000 + yearRaw else yearRaw
            if (year !in 1990..2099) return null
            return runCatching { LocalDate.of(year, monthRaw, dayRaw).toString() }.getOrNull()
        }

        isoRegex.findAll(line).forEach { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return@forEach
            val mo = m.groupValues[2].toIntOrNull() ?: return@forEach
            val d = m.groupValues[3].toIntOrNull() ?: return@forEach
            tryBuildDate(y, mo, d)?.let { matches += ParsedDateMatch(it, m.range.first) }
        }

        dmyRegex.findAll(line).forEach { m ->
            val p1 = m.groupValues[1].toIntOrNull() ?: return@forEach
            val p2 = m.groupValues[2].toIntOrNull() ?: return@forEach
            val y = m.groupValues[3].toIntOrNull() ?: return@forEach
            val iso = if (p2 > 12 && p1 in 1..12) {
                tryBuildDate(y, p1, p2)
            } else {
                tryBuildDate(y, p2, p1)
            }
            iso?.let { matches += ParsedDateMatch(it, m.range.first) }
        }

        enMonthRegex.findAll(line).forEach { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@forEach
            val mo = parseMonthNumber(m.groupValues[2]) ?: return@forEach
            val y = m.groupValues[3].toIntOrNull() ?: return@forEach
            tryBuildDate(y, mo, d)?.let { matches += ParsedDateMatch(it, m.range.first) }
        }

        enMonthFirstRegex.findAll(line).forEach { m ->
            val mo = parseMonthNumber(m.groupValues[1]) ?: return@forEach
            val d = m.groupValues[2].toIntOrNull() ?: return@forEach
            val y = m.groupValues[3].toIntOrNull() ?: return@forEach
            tryBuildDate(y, mo, d)?.let { matches += ParsedDateMatch(it, m.range.first) }
        }

        arMonthRegex.findAll(line).forEach { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@forEach
            val mo = parseMonthNumber(m.groupValues[2]) ?: return@forEach
            val y = m.groupValues[3].toIntOrNull() ?: return@forEach
            tryBuildDate(y, mo, d)?.let { matches += ParsedDateMatch(it, m.range.first) }
        }

        return matches.sortedBy { it.startIndex }.distinctBy { it.iso }
    }

    private fun extractBestDueDate(lines: List<String>): String? {
        val candidates = mutableListOf<ScoredDate>()

        val isoRegex = Regex("\\b(20\\d{2}|19\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b")
        val dmyRegex = Regex("\\b(\\d{1,2})[-/.](\\d{1,2})[-/.]((?:20|19)?\\d{2})\\b")
        val enMonthRegex = Regex(
            "\\b(\\d{1,2})\\s+(jan|january|feb|february|mar|march|apr|april|may|jun|june|jul|july|aug|august|sep|sept|september|oct|october|nov|november|dec|december)\\s*,?\\s*((?:20|19)\\d{2})\\b",
            RegexOption.IGNORE_CASE
        )
        val enMonthFirstRegex = Regex(
            "\\b(jan|january|feb|february|mar|march|apr|april|may|jun|june|jul|july|aug|august|sep|sept|september|oct|october|nov|november|dec|december)\\s+(\\d{1,2})\\s*,?\\s*((?:20|19)\\d{2})\\b",
            RegexOption.IGNORE_CASE
        )
        val arMonthRegex = Regex(
            "(\\d{1,2})\\s+(يناير|فبراير|مارس|أبريل|ابريل|مايو|يونيو|يونية|يوليو|يولية|أغسطس|اغسطس|سبتمبر|أكتوبر|اكتوبر|نوفمبر|ديسمبر)\\s+((?:20|19)\\d{2})"
        )

        fun tryBuildDate(yearRaw: Int, monthRaw: Int, dayRaw: Int): String? {
            val year = if (yearRaw < 100) 2000 + yearRaw else yearRaw
            if (year !in 1990..2099) return null
            return runCatching { LocalDate.of(year, monthRaw, dayRaw).toString() }.getOrNull()
        }

        lines.forEachIndexed { lineIdx, line ->
            val lower = line.lowercase()
            var lineScore = 10 + (lineIdx.coerceAtMost(20) / 5) // Slight preference for later schedule lines when unlabeled
            if (listOf(
                    "due", "maturity", "payment date", "pay by", "deadline",
                    "expires", "expiry", "valid until", "end date", "installment",
                    "استحقاق", "يستحق", "السداد", "موعد الدفع", "تاريخ الدفع",
                    "تاريخ الانتهاء", "نهاية", "القسط"
                ).any { lower.contains(it) }
            ) {
                lineScore += 100
            } else if (listOf("date", "dated", "تاريخ", "بتاريخ", "حرر في").any { lower.contains(it) }) {
                lineScore += 35
            }
            if (listOf("birth", "dob", "ميلاد").any { lower.contains(it) }) {
                lineScore -= 40
            }

            isoRegex.findAll(line).forEach { m ->
                val y = m.groupValues[1].toIntOrNull() ?: return@forEach
                val mo = m.groupValues[2].toIntOrNull() ?: return@forEach
                val d = m.groupValues[3].toIntOrNull() ?: return@forEach
                tryBuildDate(y, mo, d)?.let { candidates += ScoredDate(it, lineScore + 5) }
            }

            dmyRegex.findAll(line).forEach { m ->
                val p1 = m.groupValues[1].toIntOrNull() ?: return@forEach
                val p2 = m.groupValues[2].toIntOrNull() ?: return@forEach
                val y = m.groupValues[3].toIntOrNull() ?: return@forEach
                val iso = if (p2 > 12 && p1 in 1..12) {
                    tryBuildDate(y, p1, p2)
                } else {
                    tryBuildDate(y, p2, p1)
                }
                iso?.let { candidates += ScoredDate(it, lineScore) }
            }

            enMonthRegex.findAll(line).forEach { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return@forEach
                val mo = parseMonthNumber(m.groupValues[2]) ?: return@forEach
                val y = m.groupValues[3].toIntOrNull() ?: return@forEach
                tryBuildDate(y, mo, d)?.let { candidates += ScoredDate(it, lineScore + 4) }
            }

            enMonthFirstRegex.findAll(line).forEach { m ->
                val mo = parseMonthNumber(m.groupValues[1]) ?: return@forEach
                val d = m.groupValues[2].toIntOrNull() ?: return@forEach
                val y = m.groupValues[3].toIntOrNull() ?: return@forEach
                tryBuildDate(y, mo, d)?.let { candidates += ScoredDate(it, lineScore + 4) }
            }

            arMonthRegex.findAll(line).forEach { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return@forEach
                val mo = parseMonthNumber(m.groupValues[2]) ?: return@forEach
                val y = m.groupValues[3].toIntOrNull() ?: return@forEach
                tryBuildDate(y, mo, d)?.let { candidates += ScoredDate(it, lineScore + 4) }
            }
        }

        return candidates.maxByOrNull { it.score }?.iso
    }

    private fun parseMonthNumber(raw: String): Int? = when (raw.lowercase()) {
        "jan", "january", "يناير" -> 1
        "feb", "february", "فبراير" -> 2
        "mar", "march", "مارس" -> 3
        "apr", "april", "أبريل", "ابريل" -> 4
        "may", "مايو" -> 5
        "jun", "june", "يونيو", "يونية" -> 6
        "jul", "july", "يوليو", "يولية" -> 7
        "aug", "august", "أغسطس", "اغسطس" -> 8
        "sep", "sept", "september", "سبتمبر" -> 9
        "oct", "october", "أكتوبر", "اكتوبر" -> 10
        "nov", "november", "نوفمبر" -> 11
        "dec", "december", "ديسمبر" -> 12
        else -> null
    }

    private data class ScoredAmount(val cleanAmount: String, val currency: String?, val score: Int)

    private fun extractBestAmount(lines: List<String>): Pair<String?, String?> {
        val candidates = mutableListOf<ScoredAmount>()
        val amountLabels = listOf(
            "total amount", "contract value", "principal", "amount", "total",
            "price", "fee", "fees", "rent", "salary", "balance", "payment",
            "المبلغ", "إجمالي", "اجمالي", "بقيمة", "قيمة", "سعر", "أجرة", "دفعة", "مبلغًا وقدره"
        )
        val currencyTokens = listOf(
            "EGP", "L.E.", "L.E", "LE", "SAR", "AED", "USD", "EUR", "KWD", "QAR",
            "جنيه مصري", "جنيه", "ج.م", "ريال", "درهم", "دولار", "$", "£", "€"
        )
        val numberRegex = Regex("(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)")

        lines.forEach { line ->
            val lower = line.lowercase()
            val hasLabel = amountLabels.any { lower.contains(it) }
            val matchedCurrency = currencyTokens.firstOrNull { line.contains(it, ignoreCase = true) }

            if (!hasLabel && matchedCurrency == null) return@forEach

            // Skip pure date parts on lines that only discuss dates unless an explicit amount label/currency is right beside the number
            numberRegex.findAll(line).forEach { match ->
                val rawNum = match.value
                // Guard against numbers embedded inside dates like 2026-06-15 or 15/06/2026
                val startIdx = match.range.first
                val endIdx = match.range.last
                val charBefore = if (startIdx > 0) line[startIdx - 1] else ' '
                val charAfter = if (endIdx + 1 < line.length) line[endIdx + 1] else ' '
                if (charBefore in listOf('/', '-', '@', '+') || charAfter in listOf('/', '-', '@')) {
                    return@forEach
                }

                val clean = normalizeAmountNumber(rawNum) ?: return@forEach
                val numericValue = clean.toDoubleOrNull() ?: return@forEach
                if (numericValue <= 0.0 || numericValue > 1_000_000_000.0) return@forEach

                // Avoid mistaking 4-digit year for amount unless currency is explicitly nearby or decimal/comma present
                val looksLikeYear = !rawNum.contains(',') && !rawNum.contains('.') &&
                    numericValue in 1990.0..2099.0 && matchedCurrency == null
                if (looksLikeYear) return@forEach

                // Avoid 10+ digit IDs/phones without decimals or grouping commas
                if (!rawNum.contains(',') && !rawNum.contains('.') && rawNum.length >= 9) {
                    return@forEach
                }

                var score = 0
                if (hasLabel) score += 50
                if (matchedCurrency != null) score += 45
                if (lower.contains("total") || lower.contains("إجمالي") || lower.contains("المبلغ")) score += 20
                if (rawNum.contains(',') || rawNum.contains('.')) score += 10

                candidates += ScoredAmount(clean, matchedCurrency, score)
            }
        }

        val best = candidates.maxByOrNull { it.score } ?: return null to null
        return best.cleanAmount to best.currency
    }

    private fun normalizeAmountNumber(raw: String): String? {
        val cleaned = when {
            raw.contains(',') && raw.contains('.') -> raw.replace(",", "")
            Regex("^\\d{1,3}(?:,\\d{3})+$").matches(raw) -> raw.replace(",", "")
            Regex("^\\d+,\\d{1,2}$").matches(raw) -> raw.replace(",", ".")
            else -> raw.replace(",", "")
        }
        val d = cleaned.toDoubleOrNull() ?: return null
        return if (d % 1.0 == 0.0) {
            d.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')
        }
    }

    private fun detectContractType(text: String): ContractType? {
        val lower = text.lowercase()
        return when {
            listOf("promissory", "iou", "كمبيالة", "إقرار دين", "ايصال امانة", "إيصال أمانة")
                .any { lower.contains(it) } -> ContractType.PROMISSORY_NOTE
            listOf("lease", "rental", "rent", "tenancy", "landlord", "tenant", "إيجار", "ايجار", "مستأجر")
                .any { lower.contains(it) } -> ContractType.RENTAL
            listOf("loan", "advance", "borrower", "قرض", "سلفة")
                .any { lower.contains(it) } -> ContractType.LOAN
            listOf("bill of sale", "purchase agreement", "sale agreement", "buyer", "seller", "عقد بيع", "مبيع")
                .any { lower.contains(it) } -> ContractType.SALE
            listOf("service agreement", "freelance", "consulting", "employment", "work agreement", "عقد عمل", "أتعاب", "خدمة")
                .any { lower.contains(it) } -> ContractType.WORK
            listOf("borrow", "استعارة")
                .any { lower.contains(it) } -> ContractType.BORROW
            else -> null
        }
    }

    private fun extractSuggestedTitle(lines: List<String>, detectedType: ContractType?): String? {
        val headerKeywords = listOf(
            "agreement", "contract", "promissory", "note", "invoice", "receipt",
            "lease", "deed", "memorandum", "settlement",
            "عقد", "اتفاق", "كمبيالة", "إقرار", "إيصال", "سند", "مذكرة"
        )
        val ignoredPrefixes = listOf("page ", "بسم الله", "date:", "تاريخ:", "tel:", "email:")

        val keywordLine = lines.take(6).firstOrNull { line ->
            val lower = line.lowercase()
            line.length in 5..72 &&
                ignoredPrefixes.none { lower.startsWith(it) } &&
                headerKeywords.any { lower.contains(it) }
        }
        if (keywordLine != null) return keywordLine.take(70)

        val cleanFirstLine = lines.take(4).firstOrNull { line ->
            val lower = line.lowercase()
            line.length in 5..64 &&
                ignoredPrefixes.none { lower.startsWith(it) } &&
                !line.all { it.isDigit() || it in " /-.:" } &&
                !lower.contains("@")
        }
        return cleanFirstLine?.take(64) ?: detectedType?.displayLabel
    }
}

