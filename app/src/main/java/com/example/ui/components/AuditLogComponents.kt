package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.SecurityAuditEvent
import com.example.data.ContractAuditLog
import com.example.ui.theme.BorderLine
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.TajawalFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AuditLogTierFilter(val key: String, val labelAr: String) {
    ALL("all", "الكل"),
    SERVER_TRUSTED("server_trusted", "موثق بالخادم"),
    CLIENT_REPORTED("client_reported", "أحداث الجهاز"),
    LEGACY_READ_ONLY("legacy_readonly", "قديم · للقراءة فقط")
}

data class AuditTierCounts(
    val serverTrusted: Int,
    val clientReported: Int,
    val legacyReadOnly: Int
) {
    val total: Int get() = serverTrusted + clientReported + legacyReadOnly
}

fun countAuditTiers(sources: List<String>): AuditTierCounts {
    var server = 0
    var client = 0
    var legacy = 0
    for (src in sources) {
        when (AuditTrustSource.normalize(src)) {
            AuditTrustSource.SERVER_TRUSTED -> server++
            AuditTrustSource.CLIENT_REPORTED -> client++
            else -> legacy++
        }
    }
    return AuditTierCounts(serverTrusted = server, clientReported = client, legacyReadOnly = legacy)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuditTierSeparationHeader(
    counts: AuditTierCounts,
    selectedFilter: AuditLogTierFilter,
    onSelectFilter: (AuditLogTierFilter) -> Unit,
    legacyCollectionLabel: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AuditLogTierFilter.entries.forEach { tier ->
                val count = when (tier) {
                    AuditLogTierFilter.ALL -> counts.total
                    AuditLogTierFilter.SERVER_TRUSTED -> counts.serverTrusted
                    AuditLogTierFilter.CLIENT_REPORTED -> counts.clientReported
                    AuditLogTierFilter.LEGACY_READ_ONLY -> counts.legacyReadOnly
                }
                val isSelected = selectedFilter == tier
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectFilter(tier) },
                    label = {
                        Text(
                            text = "${tier.labelAr} ($count)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (tier == AuditLogTierFilter.LEGACY_READ_ONLY) {
                            NoticeAmberBg
                        } else {
                            palette.primaryTint
                        },
                        selectedLabelColor = if (tier == AuditLogTierFilter.LEGACY_READ_ONLY) {
                            NoticeAmberText
                        } else {
                            palette.primaryDark
                        }
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audit_filter_${tier.key}")
                )
            }
        }

        if (counts.legacyReadOnly > 0 || selectedFilter == AuditLogTierFilter.LEGACY_READ_ONLY) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NoticeAmberBg,
                border = BorderStroke(1.dp, NoticeAmberBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("legacy_audit_readonly_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "سجلات قديمة للقراءة فقط",
                        tint = NoticeAmberText,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Text(
                        text = "فصل السجلات القديمة ($legacyCollectionLabel): هذه السجلات غير موثقة ومعروضة للقراءة فقط كأرشيف تاريخي، وممنوع إنشاؤها أو تعديلها أو حذفها في قواعد الأمان.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = NoticeAmberText
                    )
                }
            }
        }
    }
}

@Composable
fun AuditTierSectionBanner(
    trustSource: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val normalized = AuditTrustSource.normalize(trustSource)
    val isServerTrusted = normalized == AuditTrustSource.SERVER_TRUSTED
    val isLegacy = normalized == AuditTrustSource.LEGACY_UNCLASSIFIED

    val accentColor = when {
        isServerTrusted -> palette.primaryDark
        isLegacy -> NoticeAmberText
        else -> palette.secondaryFg
    }
    val containerColor = when {
        isServerTrusted -> palette.primaryTint.copy(alpha = 0.65f)
        isLegacy -> NoticeAmberBg
        else -> palette.secondaryTint.copy(alpha = 0.7f)
    }
    val borderColor = when {
        isServerTrusted -> palette.primary.copy(alpha = 0.25f)
        isLegacy -> NoticeAmberBorder
        else -> palette.secondary.copy(alpha = 0.28f)
    }
    val icon = when {
        isServerTrusted -> Icons.Outlined.VerifiedUser
        isLegacy -> Icons.Outlined.Lock
        else -> Icons.Outlined.PhoneAndroid
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("audit_tier_header_${normalized.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${AuditTrustSource.tierTitleAr(normalized)} ($count)",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = accentColor
                    )
                }
                if (isLegacy) {
                    ReadOnlyLegacyFlagPill()
                }
            }
            Text(
                text = AuditTrustSource.tierDescriptionAr(normalized),
                fontFamily = TajawalFontFamily,
                fontSize = 10.5.sp,
                color = if (isLegacy) NoticeAmberText else InkMuted
            )
        }
    }
}

@Composable
fun ReadOnlyLegacyFlagPill(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = NoticeAmberBg,
        border = BorderStroke(1.dp, NoticeAmberBorder),
        modifier = modifier
            .semantics(mergeDescendants = true) {}
            .testTag("legacy_audit_readonly_flag")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "للقراءة فقط",
                tint = NoticeAmberText,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = "للقراءة فقط",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                color = NoticeAmberText
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuditTrustAndReadOnlyBadges(
    trustSource: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val normalized = AuditTrustSource.normalize(trustSource)
    val isServerTrusted = normalized == AuditTrustSource.SERVER_TRUSTED
    val isClientReported = normalized == AuditTrustSource.CLIENT_REPORTED
    val isLegacy = normalized == AuditTrustSource.LEGACY_UNCLASSIFIED

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = when {
                isServerTrusted -> palette.primaryTint
                isClientReported -> palette.secondaryTint
                else -> FieldBg
            },
            border = if (isLegacy) BorderStroke(1.dp, BorderLine) else null,
            modifier = Modifier
                .semantics(mergeDescendants = true) {}
                .testTag("audit_trust_badge_${normalized.lowercase()}")
        ) {
            Text(
                text = AuditTrustSource.displayLabelAr(normalized),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = when {
                    isServerTrusted -> palette.primaryDark
                    isClientReported -> palette.secondaryFg
                    else -> InkMuted
                },
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        if (isLegacy) {
            ReadOnlyLegacyFlagPill()
        }
    }
}

@Composable
fun SecurityAuditSeparatedSection(
    events: List<SecurityAuditEvent>,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    var selectedFilter by remember { mutableStateOf(AuditLogTierFilter.ALL) }
    val counts = remember(events) { countAuditTiers(events.map { it.trustSource }) }
    val timeFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    val orderedTiers = remember(selectedFilter) {
        when (selectedFilter) {
            AuditLogTierFilter.ALL -> listOf(
                AuditTrustSource.SERVER_TRUSTED,
                AuditTrustSource.CLIENT_REPORTED,
                AuditTrustSource.LEGACY_UNCLASSIFIED
            )
            AuditLogTierFilter.SERVER_TRUSTED -> listOf(AuditTrustSource.SERVER_TRUSTED)
            AuditLogTierFilter.CLIENT_REPORTED -> listOf(AuditTrustSource.CLIENT_REPORTED)
            AuditLogTierFilter.LEGACY_READ_ONLY -> listOf(AuditTrustSource.LEGACY_UNCLASSIFIED)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("security_audit_separated_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AuditTierSeparationHeader(
            counts = counts,
            selectedFilter = selectedFilter,
            onSelectFilter = { selectedFilter = it },
            legacyCollectionLabel = "securityAudit"
        )

        val visibleAny = orderedTiers.any { tier ->
            events.any { AuditTrustSource.normalize(it.trustSource) == tier }
        }
        if (!visibleAny) {
            Text(
                text = "لا توجد أحداث ضمن هذا التصنيف.",
                fontFamily = TajawalFontFamily,
                fontSize = 11.5.sp,
                color = InkMuted,
                modifier = Modifier.testTag("security_audit_empty_tier_text")
            )
        } else {
            orderedTiers.forEach { tier ->
                val tierEvents = events
                    .filter { AuditTrustSource.normalize(it.trustSource) == tier }
                    .take(if (selectedFilter == AuditLogTierFilter.ALL) 6 else 20)

                if (tierEvents.isNotEmpty()) {
                    AuditTierSectionBanner(trustSource = tier, count = events.count { AuditTrustSource.normalize(it.trustSource) == tier })

                    tierEvents.forEach { ev ->
                        val bgColor = if (ev.isLegacyReadOnly) FieldBg else palette.softSurface
                        val border = if (ev.isLegacyReadOnly) BorderStroke(1.dp, NoticeAmberBorder.copy(alpha = 0.65f)) else null
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bgColor,
                            border = border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("security_audit_item_${AuditTrustSource.normalize(ev.trustSource).lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = ev.titleAr,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (ev.severity == "ALERT" || ev.severity == "CRITICAL") NoticeAmberText else InkPrimary
                                )
                                AuditTrustAndReadOnlyBadges(trustSource = ev.trustSource)
                                Text(
                                    text = ev.detailAr,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted
                                )
                                if (ev.createdAtMs > 0L || ev.isLegacyReadOnly) {
                                    val timeStr = if (ev.createdAtMs > 0L) timeFmt.format(Date(ev.createdAtMs)) else "—"
                                    val footer = if (ev.isLegacyReadOnly) {
                                        "$timeStr · سجل تاريخي غير قابل للتعديل أو الحذف"
                                    } else {
                                        timeStr
                                    }
                                    Text(
                                        text = footer,
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 10.sp,
                                        color = if (ev.isLegacyReadOnly) NoticeAmberText else InkMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContractAuditSeparatedSection(
    logs: List<ContractAuditLog>,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    var selectedFilter by remember { mutableStateOf(AuditLogTierFilter.ALL) }
    val counts = remember(logs) { countAuditTiers(logs.map { it.trustSource }) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    val orderedTiers = remember(selectedFilter) {
        when (selectedFilter) {
            AuditLogTierFilter.ALL -> listOf(
                AuditTrustSource.SERVER_TRUSTED,
                AuditTrustSource.CLIENT_REPORTED,
                AuditTrustSource.LEGACY_UNCLASSIFIED
            )
            AuditLogTierFilter.SERVER_TRUSTED -> listOf(AuditTrustSource.SERVER_TRUSTED)
            AuditLogTierFilter.CLIENT_REPORTED -> listOf(AuditTrustSource.CLIENT_REPORTED)
            AuditLogTierFilter.LEGACY_READ_ONLY -> listOf(AuditTrustSource.LEGACY_UNCLASSIFIED)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("contract_audit_separated_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AuditTierSeparationHeader(
            counts = counts,
            selectedFilter = selectedFilter,
            onSelectFilter = { selectedFilter = it },
            legacyCollectionLabel = "auditLogs"
        )

        val visibleAny = orderedTiers.any { tier ->
            logs.any { AuditTrustSource.normalize(it.trustSource) == tier }
        }
        if (!visibleAny) {
            Text(
                text = "لا توجد أحداث ضمن هذا التصنيف.",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted,
                modifier = Modifier.testTag("contract_audit_empty_tier_text")
            )
        } else {
            orderedTiers.forEach { tier ->
                val tierLogs = logs.filter { AuditTrustSource.normalize(it.trustSource) == tier }
                if (tierLogs.isNotEmpty()) {
                    AuditTierSectionBanner(trustSource = tier, count = tierLogs.size)

                    tierLogs.forEach { log ->
                        val timeText = log.createdAt?.toDate()?.let { fmt.format(it) } ?: "الآن"
                        val bgColor = if (log.isLegacyReadOnly) FieldBg else palette.softSurface
                        val border = if (log.isLegacyReadOnly) BorderStroke(1.dp, NoticeAmberBorder.copy(alpha = 0.65f)) else null
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bgColor,
                            border = border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contract_audit_item_${AuditTrustSource.normalize(log.trustSource).lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = log.summary,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = InkPrimary
                                )
                                AuditTrustAndReadOnlyBadges(trustSource = log.trustSource)
                                val suffix = if (log.isLegacyReadOnly) " · للقراءة فقط (أرشيف غير موثوق)" else ""
                                Text(
                                    text = "${log.actorName} · $timeText · ${log.deviceInfo}$suffix",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 10.sp,
                                    color = if (log.isLegacyReadOnly) NoticeAmberText else InkMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
