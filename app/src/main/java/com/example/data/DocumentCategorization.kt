package com.example.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.HomeWork
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class DocumentCategory(
    val displayLabel: String,
    val shortLabel: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val presetTags: List<String>
) {
    RENTAL(
        displayLabel = "إيجار وعقارات",
        shortLabel = "إيجار",
        icon = Icons.Rounded.HomeWork,
        containerColor = Color(0xFFE6F3F6),
        contentColor = Color(0xFF1F6A7B),
        presetTags = listOf("إيجار", "سكن", "تأمين", "مرافق")
    ),
    EMPLOYMENT(
        displayLabel = "عمل وتوظيف",
        shortLabel = "توظيف",
        icon = Icons.Rounded.Work,
        containerColor = Color(0xFFEEEDFF),
        contentColor = Color(0xFF5D50C6),
        presetTags = listOf("توظيف", "راتب", "عمل حر", "موارد بشرية")
    ),
    PERSONAL(
        displayLabel = "شخصي",
        shortLabel = "شخصي",
        icon = Icons.Rounded.Person,
        containerColor = Color(0xFFF6EFE8),
        contentColor = Color(0xFF8B5A2B),
        presetTags = listOf("شخصي", "عائلي", "استعارة", "أمانة")
    ),
    FINANCIAL(
        displayLabel = "مالي وفواتير",
        shortLabel = "مالي",
        icon = Icons.Rounded.Payments,
        containerColor = Color(0xFFFFF0E5),
        contentColor = Color(0xFFC26425),
        presetTags = listOf("كمبيالة", "قرض", "فاتورة", "إيصال سداد")
    ),
    LEGAL(
        displayLabel = "رسمي وقانوني",
        shortLabel = "قانوني",
        icon = Icons.Rounded.Gavel,
        containerColor = Color(0xFFE8F2E4),
        contentColor = Color(0xFF3A623C),
        presetTags = listOf("رسمي", "هوية", "توكيل", "توثيق")
    ),
    GENERAL(
        displayLabel = "عام",
        shortLabel = "عام",
        icon = Icons.Rounded.Description,
        containerColor = Color(0xFFF0F2ED),
        contentColor = Color(0xFF5A5F55),
        presetTags = listOf("مستند", "أرشيف", "متابعة", "مهم")
    );

    companion object {
        fun fromRaw(raw: String?): DocumentCategory? {
            if (raw.isNullOrBlank()) return null
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
        }

        fun fromContractType(type: ContractType): DocumentCategory = when (type) {
            ContractType.RENTAL -> RENTAL
            ContractType.WORK -> EMPLOYMENT
            ContractType.BORROW, ContractType.GROUP -> PERSONAL
            ContractType.PROMISSORY_NOTE, ContractType.LOAN, ContractType.SALE -> FINANCIAL
            ContractType.GENERAL -> GENERAL
        }
    }
}

object DocumentTagHelper {
    const val MAX_TAGS = 10
    const val MAX_TAG_LENGTH = 32

    val quickSuggestedTags: List<String> = listOf(
        "إيجار",
        "توظيف",
        "شخصي",
        "مالي",
        "رسمي",
        "هوية",
        "فواتير",
        "موثق",
        "عاجل"
    )

    fun normalizeTag(raw: String): String {
        return raw.trim()
            .removePrefix("#")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_TAG_LENGTH)
    }

    fun normalizeTags(tags: Iterable<String>): List<String> {
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        for (raw in tags) {
            val clean = normalizeTag(raw)
            if (clean.isNotBlank()) {
                val key = clean.lowercase()
                if (seen.add(key)) {
                    result += clean
                    if (result.size >= MAX_TAGS) break
                }
            }
        }
        return result
    }

    fun parseTagsInput(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return normalizeTags(raw.split(',', '،', ';', '\n'))
    }

    fun suggestCategory(
        title: String = "",
        fileName: String = "",
        extractedText: String? = null,
        contractType: ContractType? = null
    ): DocumentCategory {
        val combined = buildString {
            append(title).append(' ')
            append(fileName).append(' ')
            if (!extractedText.isNullOrBlank()) {
                append(extractedText.take(4000))
            }
        }.lowercase()

        val rentalScore = countMatches(
            combined,
            "إيجار", "ايجار", "مؤجر", "مستأجر", "شقة", "عقار", "تمليك", "عين مؤجرة",
            "rent", "rental", "lease", "landlord", "tenant", "tenancy", "apartment", "property"
        )
        val employmentScore = countMatches(
            combined,
            "عمل", "توظيف", "موظف", "راتب", "أجر", "أتعاب", "خدمة", "مستقل", "دوام",
            "employment", "employee", "employer", "salary", "payroll", "freelance",
            "consulting", "service agreement", "work agreement", "job offer"
        )
        val legalScore = countMatches(
            combined,
            "توكيل", "شهر عقاري", "محكمة", "قانوني", "بطاقة", "رقم قومي", "جواز سفر",
            "هوية", "سجل تجاري", "رخصة", "ترخيص", "شهادة رسمية", "مصدق",
            "legal", "notary", "attorney", "court", "power of attorney",
            "national id", "passport", "license", "deed", "official"
        )
        val financialScore = countMatches(
            combined,
            "كمبيالة", "إيصال", "ايصال", "أمانة", "سلفة", "قرض", "فاتورة", "سداد",
            "شيك", "دفعة", "مديونية", "بيع", "شراء", "ثمن",
            "promissory", "iou", "loan", "receipt", "invoice", "payment",
            "bank", "cheque", "check", "bill of sale", "purchase"
        )
        val personalScore = countMatches(
            combined,
            "شخصي", "استعارة", "عائلي", "صديق", "جمعية", "غرض",
            "personal", "borrow", "family", "friend"
        )

        val scored = listOf(
            DocumentCategory.RENTAL to rentalScore,
            DocumentCategory.EMPLOYMENT to employmentScore,
            DocumentCategory.LEGAL to legalScore,
            DocumentCategory.FINANCIAL to financialScore,
            DocumentCategory.PERSONAL to personalScore
        ).maxByOrNull { it.second }

        if (scored != null && scored.second > 0) {
            return scored.first
        }

        if (contractType != null && contractType != ContractType.GENERAL) {
            return DocumentCategory.fromContractType(contractType)
        }
        return DocumentCategory.GENERAL
    }

    fun suggestTags(
        category: DocumentCategory,
        title: String = "",
        fileName: String = "",
        extractedText: String? = null
    ): List<String> {
        val combined = "$title $fileName ${extractedText.orEmpty().take(3000)}".lowercase()
        val picked = mutableListOf<String>()
        picked += category.shortLabel

        val keywordToTag = listOf(
            listOf("إيصال", "ايصال", "receipt") to "إيصال",
            listOf("فاتورة", "invoice") to "فاتورة",
            listOf("هوية", "بطاقة", "رقم قومي", "passport", "national id") to "هوية",
            listOf("إيجار", "ايجار", "lease", "rent") to "عقد إيجار",
            listOf("راتب", "توظيف", "salary", "employment") to "عقد عمل",
            listOf("كمبيالة", "promissory", "iou") to "كمبيالة",
            listOf("توكيل", "attorney", "notary") to "توكيل رسمي",
            listOf("pdf") to "PDF"
        )

        for ((keywords, tag) in keywordToTag) {
            if (keywords.any { combined.contains(it) }) {
                picked += tag
            }
        }
        return normalizeTags(picked).take(4)
    }

    private fun countMatches(text: String, vararg keywords: String): Int {
        var count = 0
        for (kw in keywords) {
            if (text.contains(kw)) count++
        }
        return count
    }
}
