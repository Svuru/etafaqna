package com.example.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class AgreementCategory(
    val storedValue: String,
    val displayLabel: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
) {
    GENERAL(
        storedValue = "عام",
        displayLabel = "عام",
        icon = Icons.Rounded.Description,
        containerColor = Color(0xFFEFF3E9),
        contentColor = Color(0xFF597B54)
    ),
    MONEY(
        storedValue = "مال",
        displayLabel = "مبلغ مالي",
        icon = Icons.Rounded.Payments,
        containerColor = Color(0xFFFFF0E5),
        contentColor = Color(0xFFD2834C)
    ),
    SERVICE(
        storedValue = "خدمة",
        displayLabel = "خدمة أو شغل",
        icon = Icons.Rounded.AutoAwesome,
        containerColor = Color(0xFFEEEDFF),
        contentColor = Color(0xFF8176D0)
    ),
    BORROW(
        storedValue = "استعارة",
        displayLabel = "استعارة غرض",
        icon = Icons.AutoMirrored.Rounded.OpenInNew,
        containerColor = Color(0xFFE9F3F5),
        contentColor = Color(0xFF548C9B)
    ),
    APPOINTMENT(
        storedValue = "موعد",
        displayLabel = "موعد أو مهمة",
        icon = Icons.Rounded.CalendarToday,
        containerColor = Color(0xFFEFF3E9),
        contentColor = Color(0xFF597B54)
    ),
    OTHER(
        storedValue = "أخرى",
        displayLabel = "أخرى",
        icon = Icons.Rounded.StarOutline,
        containerColor = Color(0xFFF1F2ED),
        contentColor = Color(0xFF64675F)
    );

    companion object {
        fun fromStored(value: String?): AgreementCategory {
            return entries.firstOrNull { it.storedValue == value } ?: GENERAL
        }
    }
}
