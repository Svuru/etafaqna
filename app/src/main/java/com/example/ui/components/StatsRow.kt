package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.GreenTintBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.OrangeIconFg
import com.example.ui.theme.OrangeTintBg
import com.example.ui.theme.PurpleIconFg
import com.example.ui.theme.PurpleTintBg
import com.example.ui.theme.TajawalFontFamily

@Composable
fun StatsRow(
    totalCount: Int,
    upcomingCount: Int,
    completedCount: Int,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)
    ) {
        StatCard(
            label = stringResource(R.string.stat_total),
            count = totalCount,
            icon = Icons.Rounded.ViewAgenda,
            iconBg = PurpleTintBg,
            iconTint = PurpleIconFg,
            compact = compact,
            modifier = Modifier
                .weight(1f)
                .testTag("stat_total")
        )
        StatCard(
            label = stringResource(R.string.stat_upcoming),
            count = upcomingCount,
            icon = Icons.Rounded.Schedule,
            iconBg = OrangeTintBg,
            iconTint = OrangeIconFg,
            compact = compact,
            modifier = Modifier
                .weight(1f)
                .testTag("stat_upcoming")
        )
        StatCard(
            label = stringResource(R.string.stat_completed),
            count = completedCount,
            icon = Icons.Rounded.Check,
            iconBg = GreenTintBg,
            iconTint = Color(0xFF638A57),
            compact = compact,
            modifier = Modifier
                .weight(1f)
                .testTag("stat_completed")
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    count: Int,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (compact) 13.dp else 16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 18.dp,
                vertical = if (compact) 12.dp else 16.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 34.dp else 42.dp)
                    .clip(RoundedCornerShape(if (compact) 11.dp else 14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(if (compact) 18.dp else 21.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    fontFamily = TajawalFontFamily,
                    fontSize = if (compact) 10.sp else 12.sp,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = count.toString(),
                    fontFamily = DmSansFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 19.sp else 23.sp,
                    color = InkPrimary
                )
            }
        }
    }
}
