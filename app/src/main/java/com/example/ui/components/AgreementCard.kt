package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AgreementCategory
import com.example.data.AgreementEntity
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DueSoonColor
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.GreenTintBadge
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters
import com.example.util.DueUrgency

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgreementCard(
    agreement: AgreementEntity,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val category = AgreementCategory.fromStored(agreement.category)
    val (dueLabel, urgency) = AgreementFormatters.formatDueBadge(
        agreement.dueDate,
        agreement.completed
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agreement_card_${agreement.id}"),
        shape = RoundedCornerShape(15.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(category.containerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = category.displayLabel,
                            tint = category.contentColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = agreement.title,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = InkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = if (agreement.person.isNotBlank()) {
                            "مع ${agreement.person}"
                        } else {
                            agreement.category.ifBlank { "اتفاق عام" }
                        }
                        Text(
                            text = subtitle,
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.size(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (agreement.completed) GreenTintBadge else Color(0xFFF1F2ED))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (agreement.completed) {
                            stringResource(R.string.status_completed)
                        } else {
                            stringResource(R.string.status_active)
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = if (agreement.completed) Color(0xFF5A8050) else InkMuted
                    )
                }
            }

            if (agreement.details.isNotBlank()) {
                Spacer(modifier = Modifier.height(11.dp))
                Text(
                    text = agreement.details,
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = InkDetails
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFFF0F1EC), thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    if (dueLabel.isNotEmpty()) {
                        val dueColor = when (urgency) {
                            DueUrgency.OVERDUE -> OverdueColor
                            DueUrgency.DUE_SOON -> DueSoonColor
                            DueUrgency.NORMAL -> InkMuted
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = dueColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = dueLabel,
                                fontFamily = TajawalFontFamily,
                                fontWeight = if (urgency == DueUrgency.NORMAL) FontWeight.Normal else FontWeight.Bold,
                                fontSize = 11.sp,
                                color = dueColor
                            )
                        }
                    }

                    agreement.amount?.let { amount ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Payments,
                                contentDescription = null,
                                tint = InkMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${AgreementFormatters.formatAmount(amount)} ${stringResource(R.string.currency_egp)}",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CardTextAction(
                        label = stringResource(R.string.action_share),
                        color = Color(0xFF81847C),
                        onClick = onShare,
                        testTag = "share_${agreement.id}"
                    )
                    CardTextAction(
                        label = stringResource(R.string.action_edit),
                        color = Color(0xFF81847C),
                        onClick = onEdit,
                        testTag = "edit_${agreement.id}"
                    )
                    CardTextAction(
                        label = if (agreement.completed) {
                            stringResource(R.string.action_reopen)
                        } else {
                            stringResource(R.string.action_complete)
                        },
                        color = GreenPrimary,
                        onClick = onToggleComplete,
                        testTag = "toggle_${agreement.id}"
                    )
                    CardTextAction(
                        label = stringResource(R.string.action_delete),
                        color = OverdueColor,
                        onClick = onDelete,
                        testTag = "delete_${agreement.id}"
                    )
                }
            }
        }
    }
}

@Composable
private fun CardTextAction(
    label: String,
    color: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = TajawalFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = color
        )
    }
}
