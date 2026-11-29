package com.example.util

import com.example.data.ContractRecord
import com.example.data.ContractStatus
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

    fun buildInviteShareText(contract: ContractRecord): String {
        return listOfNotNull(
            "دعوة لمراجعة وتوقيع عقد على «اتفقنا»",
            "العنوان: ${contract.title}",
            "النوع: ${contract.typeEnum.displayLabel}",
            "المنشئ: ${contract.creatorName}",
            contract.amount?.let { "المبلغ: ${formatAmount(it)} ${contract.currency}" },
            contract.dueDate?.takeIf { it.isNotBlank() }?.let {
                val f = formatDate(it)
                if (f.isNotEmpty()) "الموعد: $f" else null
            },
            "",
            "كود الدعوة السري للانضمام: ${contract.inviteCode}",
            "افتح تطبيق «اتفقنا» -> اختر «انضمام بكود دعوة» -> أدخل الكود أعلاه للمراجعة والتوقيع الرقمي."
        ).joinToString("\n")
    }

    fun buildSummaryShareText(contract: ContractRecord): String {
        return listOfNotNull(
            "${contract.typeEnum.displayLabel}: ${contract.title}",
            "المنشئ: ${contract.creatorName}",
            contract.invitedPartyName.takeIf { it.isNotBlank() }?.let { "الطرف المدعو: $it" },
            contract.terms.takeIf { it.isNotBlank() }?.let { "البنود: $it" },
            contract.dueDate?.takeIf { it.isNotBlank() }?.let {
                val f = formatDate(it)
                if (f.isNotEmpty()) "الموعد: $f" else null
            },
            contract.amount?.let { "المبلغ: ${formatAmount(it)} ${contract.currency}" },
            "الحالة: ${contract.statusEnum.displayLabel}",
            "التوقيعات المسجلة: ${contract.signatureCount}",
            "البصمة الرقمية (SHA-256): ${contract.snapshotHash.take(24)}...",
            if (contract.statusEnum != ContractStatus.COMPLETED) "كود الدعوة: ${contract.inviteCode}" else null,
            "",
            "تم إعداد هذا الملخص باستخدام «اتفقنا» — أرشيف موثق لتنظيم الاتفاقات وليس مستندًا قانونيًا رسميًا."
        ).joinToString("\n")
    }
}

enum class DueUrgency {
    NORMAL,
    DUE_SOON,
    OVERDUE
}
