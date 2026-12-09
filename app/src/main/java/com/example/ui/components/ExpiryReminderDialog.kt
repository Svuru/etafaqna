package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.ContractExpiryReminder
import com.example.data.ExpiryReminderRepository
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.DueSoonColor
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters
import com.example.util.ExtractedExpiryDateCandidate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpiryReminderDialog(
    documentName: String,
    candidates: List<ExtractedExpiryDateCandidate>,
    existingReminder: ContractExpiryReminder?,
    defaultLeadDays: Int = 7,
    onDismiss: () -> Unit,
    onConfirm: (expiryDateIso: String, leadDays: Int, sourceSnippet: String?) -> Unit,
    onDelete: ((reminderId: String) -> Unit)? = null
) {
    val palette = LocalAppPalette.current
    val initialIso = remember(existingReminder, candidates) {
        existingReminder?.expiryDateIso?.takeIf { it.isNotBlank() }
            ?: candidates.firstOrNull()?.isoDate
            ?: LocalDate.now().plusMonths(1).toString()
    }
    var selectedDateIso by remember(initialIso) { mutableStateOf(initialIso) }
    var selectedSnippet by remember(existingReminder, candidates) {
        mutableStateOf(
            existingReminder?.sourceSnippet
                ?: candidates.firstOrNull { it.isoDate == initialIso }?.sourceLine
        )
    }
    var selectedLeadDays by remember(existingReminder, defaultLeadDays) {
        mutableIntStateOf(existingReminder?.leadDays ?: defaultLeadDays.coerceIn(0, 180))
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val leadOptions = remember {
        listOf(
            0 to "نفس اليوم",
            1 to "قبل يوم",
            3 to "قبل 3 أيام",
            7 to "قبل أسبوع",
            14 to "قبل 14 يومًا",
            30 to "قبل شهر"
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("expiry_reminder_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.primaryTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "تذكير انتهاء العقد",
                            tint = palette.primaryDark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (existingReminder != null) {
                                "تعديل تذكير انتهاء العقد"
                            } else {
                                "تذكير انتهاء العقد من OCR"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = documentName,
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (candidates.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = "نتائج المسح الضوئي",
                                tint = palette.primaryDark,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "التواريخ المستخرجة عبر ML Kit:",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primaryDark
                            )
                        }

                        candidates.forEachIndexed { idx, candidate ->
                            val isSelected = selectedDateIso == candidate.isoDate
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) palette.primaryTint else palette.softSurface,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) palette.primary else palette.cardBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        selectedDateIso = candidate.isoDate
                                        selectedSnippet = candidate.sourceLine
                                    }
                                    .testTag("ocr_expiry_candidate_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = AgreementFormatters.formatDate(candidate.isoDate)
                                                    .ifBlank { candidate.isoDate },
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = InkPrimary
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (candidate.isExplicitExpiry) {
                                                    palette.secondaryTint
                                                } else {
                                                    CardWhite
                                                }
                                            ) {
                                                Text(
                                                    text = candidate.labelHint,
                                                    fontFamily = TajawalFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = if (candidate.isExplicitExpiry) {
                                                        palette.secondaryFg
                                                    } else {
                                                        InkMuted
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = candidate.sourceLine,
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkDetails,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "محدد",
                                            tint = palette.primaryDark,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "تاريخ انتهاء العقد المعتمد",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = InkPrimary
                    )
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.cardBorder),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("pick_expiry_date_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "اختيار التاريخ",
                            tint = palette.primaryDark,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${AgreementFormatters.formatDate(selectedDateIso).ifBlank { selectedDateIso }} ($selectedDateIso)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "تغيير",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = palette.primaryDark
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "موعد التنبيه قبل الانتهاء",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = InkPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        leadOptions.forEach { (days, label) ->
                            FilterChip(
                                selected = selectedLeadDays == days,
                                onClick = { selectedLeadDays = days },
                                label = {
                                    Text(
                                        text = label,
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = if (selectedLeadDays == days) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primaryTint,
                                    selectedLabelColor = palette.primaryDark
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lead_days_chip_$days")
                            )
                        }
                    }
                }

                val triggerDate = remember(selectedDateIso, selectedLeadDays) {
                    ExpiryReminderRepository.calculateTriggerDate(selectedDateIso, selectedLeadDays)
                }
                val expiryDelta = remember(selectedDateIso) {
                    AgreementFormatters.dayDelta(selectedDateIso)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val triggerFormatted = triggerDate?.let { AgreementFormatters.formatDate(it.toString()) }
                            ?.ifBlank { triggerDate.toString() }
                            ?: selectedDateIso
                        Text(
                            text = if (selectedLeadDays == 0) {
                                "سيتم تنبيهك يوم الانتهاء: $triggerFormatted"
                            } else {
                                "سيصلك إشعار التنبيه يوم: $triggerFormatted (الساعة 9:00 صباحًا)"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.primaryDark
                        )
                        expiryDelta?.let { d ->
                            val statusNote = when {
                                d < 0L -> "ملاحظة: هذا التاريخ مرّ منذ ${-d} يوم."
                                d == 0L -> "ملاحظة: هذا العقد ينتهي اليوم."
                                else -> "متبقي $d يومًا حتى تاريخ انتهاء العقد."
                            }
                            Text(
                                text = statusNote,
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = if (d < 0L) OverdueColor else InkDetails
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (existingReminder != null && onDelete != null) {
                        TextButton(
                            onClick = { onDelete(existingReminder.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("delete_expiry_reminder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "حذف التذكير",
                                tint = OverdueColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "إلغاء",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = OverdueColor
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "إغلاق",
                            fontFamily = TajawalFontFamily,
                            color = InkMuted
                        )
                    }
                    Button(
                        onClick = { onConfirm(selectedDateIso, selectedLeadDays, selectedSnippet) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_expiry_reminder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AlarmAdd,
                            contentDescription = "حفظ التذكير",
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (existingReminder != null) "تحديث التذكير" else "تفعيل التذكير",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = remember(selectedDateIso) {
            runCatching {
                LocalDate.parse(selectedDateIso)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull() ?: System.currentTimeMillis()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .toString()
                            selectedDateIso = picked
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("تأكيد", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("إلغاء", fontFamily = TajawalFontFamily)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
fun ExtractedExpiryDatesBannerCard(
    documentName: String,
    candidates: List<ExtractedExpiryDateCandidate>,
    activeReminder: ContractExpiryReminder?,
    onOpenReminderDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (candidates.isEmpty() && activeReminder == null) return
    val palette = LocalAppPalette.current
    val topCandidate = candidates.firstOrNull()
    val displayIso = activeReminder?.expiryDateIso ?: topCandidate?.isoDate.orEmpty()
    val formattedDate = AgreementFormatters.formatDate(displayIso).ifBlank { displayIso }
    val delta = AgreementFormatters.dayDelta(displayIso)
    val isUrgent = delta != null && delta <= 7L

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isUrgent) NoticeAmberBg else palette.surface,
        border = BorderStroke(
            1.dp,
            if (isUrgent) NoticeAmberBorder else palette.cardBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("extracted_expiry_banner_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isUrgent) palette.secondaryTint else palette.primaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (activeReminder != null) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.DocumentScanner
                        },
                        contentDescription = "تاريخ انتهاء مستخرج",
                        tint = if (isUrgent) DueSoonColor else palette.primaryDark,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeReminder != null) {
                            "تذكير انتهاء العقد مفعّل"
                        } else {
                            "تم رصد تاريخ انتهاء من المستند (ML Kit)"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isUrgent) NoticeAmberText else InkPrimary
                    )
                    Text(
                        text = "$documentName · $formattedDate ($displayIso)",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkDetails,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            topCandidate?.sourceLine?.takeIf { it.isNotBlank() }?.let { snippet ->
                Text(
                    text = "«$snippet»",
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (activeReminder != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.primaryTint
                    ) {
                        Text(
                            text = if (activeReminder.leadDays == 0) {
                                "تنبيه في نفس اليوم ✓"
                            } else {
                                "تنبيه قبل ${activeReminder.leadDays} يوم ✓"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.primaryDark,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (candidates.size > 1) {
                            "${candidates.size} تواريخ مرصودة"
                        } else {
                            "جاهز للجدولة"
                        },
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkMuted
                    )
                }

                Button(
                    onClick = onOpenReminderDialog,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_expiry_reminder_dialog_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AlarmAdd,
                        contentDescription = "تعيين تذكير",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (activeReminder != null) "تعديل التذكير" else "تعيين تذكير",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun UpcomingExpiryRemindersHomeCard(
    reminders: List<ContractExpiryReminder>,
    onReminderClick: (ContractExpiryReminder) -> Unit,
    modifier: Modifier = Modifier
) {
    if (reminders.isEmpty()) return
    val palette = LocalAppPalette.current
    val visibleReminders = remember(reminders) { reminders.take(3) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("upcoming_expiry_reminders_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.primaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = "تذكيرات انتهاء العقود",
                        tint = palette.primaryDark,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "تذكيرات انتهاء العقود (${reminders.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            visibleReminders.forEach { reminder ->
                val delta = AgreementFormatters.dayDelta(reminder.expiryDateIso)
                val formatted = AgreementFormatters.formatDate(reminder.expiryDateIso)
                    .ifBlank { reminder.expiryDateIso }
                val badgeText = when {
                    delta == null -> formatted
                    delta < 0L -> "منتهٍ منذ ${-delta} يوم"
                    delta == 0L -> "ينتهي اليوم"
                    delta == 1L -> "ينتهي غدًا"
                    else -> "متبقي $delta يوم"
                }
                val badgeBg = when {
                    delta != null && delta < 0L -> Color(0xFFFFECEA)
                    delta != null && delta <= reminder.leadDays -> NoticeAmberBg
                    else -> palette.softSurface
                }
                val badgeFg = when {
                    delta != null && delta < 0L -> OverdueColor
                    delta != null && delta <= reminder.leadDays -> DueSoonColor
                    else -> palette.primaryDark
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { onReminderClick(reminder) }
                        .testTag("upcoming_expiry_item_${reminder.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = reminder.documentName,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "الانتهاء: $formatted · تنبيه قبل ${reminder.leadDays} يوم",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = badgeText,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
