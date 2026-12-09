package com.egycloud.secureid.identity

import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class EgyptianIdParsedFields(
    val nationalId14: String? = null,
    val fullNameArabic: String? = null,
    val addressArabic: String? = null,
    val dobIso: String? = null,
    val expiryIso: String? = null,
    val genderAr: String? = null,
    val governorateCode: String? = null,
    val rawNormalizedText: String = ""
) {
    val hasAnyExtractedField: Boolean
        get() = listOfNotNull(
            nationalId14,
            fullNameArabic,
            addressArabic,
            dobIso,
            expiryIso
        ).isNotEmpty()
}

/**
 * Pure-Kotlin parser for Egyptian National ID OCR text (front & back),
 * converting Arabic-Indic digits (٠-٩) and extracting candidate ID number, Arabic name,
 * address, DOB, gender, and expiry date for user review.
 */
class EgyptianNationalIdParser(
    private val identityManager: IdentityVerificationManager = IdentityVerificationManager()
) {
    companion object {
        private val DIACRITICS_TATWEEL_REGEX = Regex("[\\u0640\\u064B-\\u065F\\u0670]")
        private val ARABIC_WORD_REGEX = Regex("^[\\u0621-\\u064A]{2,}$")
        private val ISO_DATE_REGEX = Regex("\\b(20\\d{2}|19\\d{2})[-/.](0?[1-9]|1[0-2])[-/.](0?[1-9]|[12]\\d|3[01])\\b")
        private val DMY_DATE_REGEX = Regex("\\b(0?[1-9]|[12]\\d|3[01])[-/.](0?[1-9]|1[0-2])[-/.](20\\d{2}|19\\d{2})\\b")

        private val BOILERPLATE_TERMS = listOf(
            "جمهورية مصر",
            "مصر العربية",
            "وزارة الداخلية",
            "مصلحة الأحوال",
            "الأحوال المدنية",
            "بطاقة تحقيق",
            "تحقيق الشخصية",
            "الرقم القومي",
            "تاريخ الميلاد",
            "محل الإقامة",
            "محل الاقامة",
            "سارية حتى",
            "ساريه حتى",
            "صالحة حتى",
            "تاريخ الانتهاء",
            "تاريخ الإصدار",
            "بطاقة سارية",
            "الديانة",
            "الحالة الاجتماعية",
            "النوع",
            "ذكر",
            "أنثى",
            "انثى",
            "مسلم",
            "مسلمة",
            "مسيحي",
            "مسيحية",
            "متزوج",
            "متزوجة",
            "أعزب",
            "انسة",
            "آنسة",
            "حاصل على",
            "بكالوريوس",
            "ليسانس",
            "مهندس",
            "طبيب",
            "محاسب",
            "طالب",
            "موظف",
            "عامل",
            "بدون عمل",
            "الزوج"
        )

        private val ADDRESS_KEYWORDS = listOf(
            "شارع", "ش ", "ش/", "ميدان", "حي ", "حى ", "قسم ", "مركز ", "قرية ", "مدينة ",
            "عمارة", "شقة", "برج", "كفر ", "القاهرة", "الجيزة", "الإسكندرية", "الاسكندرية",
            "الدقهلية", "الشرقية", "المنوفية", "القليوبية", "البحيرة", "الغربية", "الفيوم",
            "المنيا", "أسيوط", "سوهاج", "قنا", "الأقصر", "أسوان", "دمياط", "بورسعيد",
            "الإسماعيلية", "السويس", "بني سويف", "البحر الأحمر", "الوادي الجديد", "مطروح",
            "سيناء"
        )
    }

    fun normalizeArabicDigits(input: String): String {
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

    fun cleanArabicText(input: String): String {
        return normalizeArabicDigits(input)
            .replace(DIACRITICS_TATWEEL_REGEX, "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
    }

    fun parse(frontOcrText: String, backOcrText: String = ""): EgyptianIdParsedFields {
        val cleanFront = cleanArabicText(frontOcrText)
        val cleanBack = cleanArabicText(backOcrText)
        val combined = listOf(cleanFront, cleanBack).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.isBlank()) {
            return EgyptianIdParsedFields(rawNormalizedText = "")
        }

        val nid14 = extractValidEgyptNationalId(combined)
        val nidInfo = nid14?.let(identityManager::parseEgyptNationalId)
        val dobIso = nidInfo?.dobIso ?: extractExplicitDob(combined)
        val expiryIso = extractExpiryDate(cleanBack.ifBlank { combined }, combined)
        val fullName = extractArabicFullName(cleanFront.ifBlank { combined })
        val address = extractArabicAddress(cleanFront.ifBlank { combined })
        val genderAr = when (nidInfo?.gender) {
            "MALE" -> "ذكر"
            "FEMALE" -> "أنثى"
            else -> extractExplicitGender(combined)
        }

        return EgyptianIdParsedFields(
            nationalId14 = nid14,
            fullNameArabic = fullName,
            addressArabic = address,
            dobIso = dobIso,
            expiryIso = expiryIso,
            genderAr = genderAr,
            governorateCode = nidInfo?.governorateCode,
            rawNormalizedText = combined.trim()
        )
    }

    fun extractValidEgyptNationalId(text: String): String? {
        val normalized = normalizeArabicDigits(text)
        val directMatches = Regex("(?:^|\\D)([23]\\d{13})(?=\\D|$)")
            .findAll(normalized)
            .map { it.groupValues[1] }
            .toList()
        for (candidate in directMatches) {
            if (identityManager.parseEgyptNationalId(candidate) != null) {
                return candidate
            }
        }
        // Fallback: OCR occasionally injects single spaces inside 14-digit number groups
        val spacedMatches = Regex("([23](?:[ \\t]?\\d){13})")
            .findAll(normalized)
            .map { it.groupValues[1].filter(Char::isDigit) }
            .filter { it.length == 14 }
            .toList()
        for (candidate in spacedMatches) {
            if (identityManager.parseEgyptNationalId(candidate) != null) {
                return candidate
            }
        }
        return directMatches.firstOrNull() ?: spacedMatches.firstOrNull()
    }

    private fun extractArabicFullName(text: String): String? {
        val lines = text.lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotBlank() }

        // 1) Explicit label e.g. "الاسم: محمد أحمد علي"
        for (line in lines) {
            val match = Regex("^(?:الاسم|اسم|الإسم)\\s*[:\\-/]?\\s*(.+)$").find(line)
            if (match != null) {
                val candidate = cleanCandidateName(match.groupValues[1])
                if (candidate != null) return candidate
            }
        }

        // 2) Typical Egyptian National ID front has first name line followed by patronymic family line
        val nameLines = mutableListOf<String>()
        for (line in lines) {
            if (isBoilerplateOrAddressLine(line)) {
                if (nameLines.isNotEmpty()) break
                continue
            }
            if (line.any { it.isDigit() }) {
                if (nameLines.isNotEmpty()) break
                continue
            }
            val cleaned = cleanCandidateName(line) ?: continue
            val wordCount = cleaned.split(' ').size
            if (wordCount in 1..5) {
                nameLines += cleaned
                if (nameLines.size == 2) break
            }
        }

        val combined = nameLines.joinToString(" ").trim()
        val totalWords = combined.split(' ').filter { it.isNotBlank() }.size
        return combined.takeIf { totalWords in 2..7 && it.length in 5..72 }
    }

    private fun cleanCandidateName(raw: String): String? {
        val cleaned = raw
            .replace(Regex("[^\\u0621-\\u064A\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length < 3 || cleaned.length > 64) return null
        if (BOILERPLATE_TERMS.any { cleaned.contains(it) }) return null
        if (ADDRESS_KEYWORDS.any { cleaned.contains(it.trim()) }) return null
        val words = cleaned.split(' ').filter { ARABIC_WORD_REGEX.matches(it) }
        if (words.isEmpty()) return null
        return words.joinToString(" ")
    }

    private fun isBoilerplateOrAddressLine(line: String): Boolean {
        return BOILERPLATE_TERMS.any { line.contains(it) } ||
            ADDRESS_KEYWORDS.any { line.contains(it) }
    }

    private fun extractArabicAddress(text: String): String? {
        val lines = text.lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotBlank() }

        lines.forEachIndexed { idx, line ->
            val explicit = Regex("^(?:العنوان|محل الإقامة|محل الاقامة)\\s*[:\\-/]?\\s*(.+)$").find(line)
            if (explicit != null) {
                val value = explicit.groupValues[1].trim()
                if (value.length >= 6) return value.take(120)
                val next = lines.getOrNull(idx + 1)
                if (!next.isNullOrBlank()) return next.take(120)
            }
        }

        val addressMatches = lines.filter { line ->
            !BOILERPLATE_TERMS.any { line.contains(it) } &&
                ADDRESS_KEYWORDS.any { line.contains(it) }
        }
        return addressMatches.take(2)
            .joinToString(" - ")
            .trim()
            .takeIf { it.length >= 6 }
            ?.take(120)
    }

    private fun extractExplicitDob(text: String): String? {
        val lines = text.lines()
        for (line in lines) {
            if (line.contains("الميلاد") || line.contains("birth", ignoreCase = true) || line.contains("dob", ignoreCase = true)) {
                findDatesInLine(line).firstOrNull()?.let { return it.format(DateTimeFormatter.ISO_LOCAL_DATE) }
            }
        }
        return null
    }

    private fun extractExpiryDate(preferredBackText: String, fallbackAllText: String): String? {
        val searchTexts = listOf(preferredBackText, fallbackAllText).distinct()
        for (source in searchTexts) {
            val lines = source.lines()
            for (line in lines) {
                if (line.contains("سارية") || line.contains("ساريه") ||
                    line.contains("صالحة") || line.contains("انتهاء") ||
                    line.contains("expiry", ignoreCase = true) || line.contains("valid", ignoreCase = true)
                ) {
                    findDatesInLine(line).maxOrNull()?.let { return it.format(DateTimeFormatter.ISO_LOCAL_DATE) }
                }
            }
        }

        // Fallback: latest date >= 2018 on the back/card
        val allDates = findDatesInLine(preferredBackText) + findDatesInLine(fallbackAllText)
        return allDates
            .filter { it.year >= 2018 }
            .maxOrNull()
            ?.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private fun findDatesInLine(text: String): List<LocalDate> {
        val normalized = normalizeArabicDigits(text)
        val out = mutableListOf<LocalDate>()
        ISO_DATE_REGEX.findAll(normalized).forEach { m ->
            runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()?.let(out::add)
        }
        DMY_DATE_REGEX.findAll(normalized).forEach { m ->
            runCatching {
                LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
            }.getOrNull()?.let(out::add)
        }
        return out
    }

    private fun extractExplicitGender(text: String): String? {
        return when {
            text.contains("أنثى") || text.contains("انثى") -> "أنثى"
            text.contains("ذكر") -> "ذكر"
            else -> null
        }
    }
}
