package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiAnalysisUiState
import com.example.ai.AiObligationItem
import com.example.ai.AiSummaryResult
import com.example.ui.theme.BorderLine
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily

@Composable
fun OfflineCacheBanner(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = NoticeAmberBg,
            border = BorderStroke(1.dp, NoticeAmberBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("offline_cache_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = "وضع عدم الاتصال",
                    tint = NoticeAmberText,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "وضع عدم الاتصال — يتم عرض النسخة المخزنة محليًا",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = NoticeAmberText
                    )
                    Text(
                        text = "يمكنك استعراض العقود والمساحات المشتركة والمستندات المحفوظة، وسيتم المزامنة عند عودة الإنترنت.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = NoticeAmberText.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSummaryChecklistCard(
    title: String,
    subtitle: String,
    analyzeButtonLabel: String,
    aiState: AiAnalysisUiState,
    onAnalyze: () -> Unit,
    onToggleObligation: (String) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.28f)),
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_ai_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.primaryTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "تلخيص بالذكاء الاصطناعي",
                            tint = palette.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = subtitle,
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkMuted
                        )
                    }
                }

                if (aiState is AiAnalysisUiState.Success) {
                    OutlinedButton(
                        onClick = onAnalyze,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("${testTagPrefix}_reanalyze_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "تحديث التحليل",
                            tint = palette.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "تحديث",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.primary
                        )
                    }
                }
            }

            when (aiState) {
                AiAnalysisUiState.Idle -> {
                    Text(
                        text = "استخرج ملخصًا واضحًا وأهم التواريخ والمبالغ وقائمة التزامات تفاعلية من بنود العقد والمستندات الممسوحة ضوئيًا.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkDetails,
                        lineHeight = 18.sp
                    )
                    Button(
                        onClick = onAnalyze,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("${testTagPrefix}_analyze_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = analyzeButtonLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                AiAnalysisUiState.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.softSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = palette.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "جاري تحليل النصوص والمستندات واستخراج التواريخ والالتزامات...",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = InkPrimary
                            )
                        }
                    }
                }

                is AiAnalysisUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OverdueColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = OverdueColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = aiState.message,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = OverdueColor
                                )
                            }
                            OutlinedButton(
                                onClick = onAnalyze,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("${testTagPrefix}_retry_ai_button")
                            ) {
                                Text(
                                    text = "إعادة المحاولة",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = OverdueColor
                                )
                            }
                        }
                    }
                }

                is AiAnalysisUiState.Success -> {
                    AiSuccessContent(
                        result = aiState.result,
                        onToggleObligation = onToggleObligation
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSuccessContent(
    result: AiSummaryResult,
    onToggleObligation: (String) -> Unit
) {
    val palette = LocalAppPalette.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.softSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "الملخص التنفيذي",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = palette.primaryDark
            )
            Text(
                text = result.summary,
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkPrimary,
                lineHeight = 20.sp
            )
        }
    }

    if (result.keyDates.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "التواريخ الرئيسية (${result.keyDates.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                result.keyDates.forEach { d ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.primaryTint,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.2f))
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                text = "${d.label}: ${d.date}",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = palette.primaryDark
                            )
                            if (d.significance.isNotBlank()) {
                                Text(
                                    text = d.significance,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 10.sp,
                                    color = InkDetails,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (result.keyAmounts.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Payments,
                    contentDescription = null,
                    tint = palette.secondaryFg,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "المبالغ والالتزامات المالية (${result.keyAmounts.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )
            }
            result.keyAmounts.forEach { amt ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.secondaryTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = amt.label,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = InkPrimary
                            )
                            if (amt.partyOrDirection.isNotBlank()) {
                                Text(
                                    text = amt.partyOrDirection,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = amt.amountText,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            color = palette.secondaryFg
                        )
                    }
                }
            }
        }
    }

    if (result.obligations.isNotEmpty()) {
        val completedCount = result.obligations.count { it.completed }
        HorizontalDivider(color = BorderLine)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "قائمة الالتزامات والمهام",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = InkPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.primaryTint
                ) {
                    Text(
                        text = "$completedCount / ${result.obligations.size} مكتمل",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = palette.primaryDark,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            result.obligations.forEach { item ->
                ObligationChecklistRow(
                    item = item,
                    onToggle = { onToggleObligation(item.id) }
                )
            }
        }
    }
}

@Composable
private fun ObligationChecklistRow(
    item: AiObligationItem,
    onToggle: () -> Unit
) {
    val palette = LocalAppPalette.current
    val priorityLabel = when (item.priority.uppercase()) {
        "HIGH" -> "أولوية عالية"
        "LOW" -> "منخفضة"
        else -> "متوسطة"
    }
    val priorityColor = when (item.priority.uppercase()) {
        "HIGH" -> OverdueColor
        "LOW" -> InkMuted
        else -> palette.primaryDark
    }

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (item.completed) palette.softSurface else FieldBg,
        border = BorderStroke(
            1.dp,
            if (item.completed) palette.primary.copy(alpha = 0.25f) else BorderLine
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onToggle)
            .minimumInteractiveComponentSize()
            .testTag("ai_obligation_item_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Checkbox(
                checked = item.completed,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.primary,
                    checkmarkColor = Color.White
                )
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.description,
                    fontFamily = TajawalFontFamily,
                    fontWeight = if (item.completed) FontWeight.Normal else FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = if (item.completed) InkMuted else InkPrimary,
                    textDecoration = if (item.completed) TextDecoration.LineThrough else null,
                    lineHeight = 18.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.partyRole,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = palette.primaryDark
                    )
                    Text(
                        text = "· $priorityLabel",
                        fontFamily = TajawalFontFamily,
                        fontSize = 10.sp,
                        color = priorityColor
                    )
                    if (!item.dueDate.isNullOrBlank()) {
                        Text(
                            text = "· الموعد: ${item.dueDate}",
                            fontFamily = TajawalFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }
                    if (item.completed) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "منجز",
                            tint = palette.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}
