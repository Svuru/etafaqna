package com.example.util

import com.example.data.AgreementEntity
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object AgreementFormatters {
    private val arabicLocale: Locale = Locale.forLanguageTag("ar-EG")

    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM yyyy", arabicLocale)

    fun formatDate(dateString: String?): String {
        if (dateString.isNullOrBlank()) return ""
        return runCatching {
            LocalDate.parse(dateString).format(dateFormatter)
        }.getOrDefault("")
    }

    fun dayDelta(dateString: String?): Long? {
        if (dateString.isNullOrBlank()) return null
        return runCatching {
            val due = LocalDate.parse(dateString)
            ChronoUnit.DAYS.between(LocalDate.now(), due)
        }.getOrNull()
    }

    fun formatAmount(value: Double): String {
        val formatter = NumberFormat.getNumberInstance(arabicLocale).apply {
            maximumFractionDigits = 2
        }
        return formatter.format(value)
    }

    fun formatDueBadge(dueDate: String?, completed: Boolean): Pair<String, DueUrgency> {
        val base = formatDate(dueDate)
        if (base.isEmpty()) return "" to DueUrgency.NORMAL
        val delta = dayDelta(dueDate) ?: return base to DueUrgency.NORMAL
        if (completed) return base to DueUrgency.NORMAL
        return when {
            delta < 0 -> "$base · متأخر" to DueUrgency.OVERDUE
            delta == 0L -> "$base · اليوم" to DueUrgency.DUE_SOON
            delta <= 3L -> "$base · بعد $delta يوم" to DueUrgency.DUE_SOON
            else -> base to DueUrgency.NORMAL
        }
    }

    fun buildShareText(item: AgreementEntity): String {
        return listOfNotNull(
            "اتفاق: ${item.title}",
            item.person.takeIf { it.isNotBlank() }?.let { "مع: $it" },
            item.category.takeIf { it.isNotBlank() }?.let { "النوع: $it" },
            item.details.takeIf { it.isNotBlank() }?.let { "التفاصيل: $it" },
            item.dueDate?.takeIf { it.isNotBlank() }?.let {
                val formatted = formatDate(it)
                if (formatted.isNotEmpty()) "الموعد: $formatted" else null
            },
            item.amount?.let { "المبلغ: ${formatAmount(it)} جنيه" },
            "الحالة: ${if (item.completed) "مكتمل" else "قيد المتابعة"}",
            "",
            "تم إعداد هذا الملخص باستخدام «اتفقنا» — للتنظيم والتذكير فقط، وليس مستندًا قانونيًا."
        ).joinToString("\n")
    }
}

enum class DueUrgency {
    NORMAL,
    DUE_SOON,
    OVERDUE
}
