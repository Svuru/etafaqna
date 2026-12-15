package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.BorderLine
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily

@Composable
fun BrandLogo(
    modifier: Modifier = Modifier,
    markSize: Dp = 34.dp,
    fontSize: Int = 23,
    onClick: (() -> Unit)? = null
) {
    val palette = LocalAppPalette.current
    Icon(
        painter = painterResource(R.drawable.etafaqna_wordmark),
        contentDescription = stringResource(R.string.app_name),
        tint = palette.primaryDark,
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .height(markSize + (fontSize / 3).dp).aspectRatio(1645f / 792f)
    )
}

@Composable
fun BrandHeader(onThemes: () -> Unit, onSettings: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { BrandLogo(markSize = 39.dp) }
        HeaderAction("الثيمات", Icons.Rounded.Palette, "themes_button", onThemes)
        if (onSettings != null) HeaderAction("الإعدادات", Icons.Rounded.Settings, "settings_button", onSettings)
    }
}

@Composable
private fun HeaderAction(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                         tag: String, action: () -> Unit) {
    val p = LocalAppPalette.current
    Surface(onClick = action, shape = RoundedCornerShape(16.dp),
        color = if (tag == "themes_button") p.primaryTint else p.surface,
        border = BorderStroke(1.dp, p.cardBorder),
        modifier = Modifier.testTag(tag)) {
        Column(Modifier.widthIn(min = 70.dp, max = 96.dp).padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = p.primaryDark, modifier = Modifier.size(20.dp))
            Text(title, fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 13.sp, lineHeight = 19.sp, color = p.primaryDark)
        }
    }
}

@Composable
fun WelcomePanel() {
    val p = LocalAppPalette.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF102B2D), p.primaryDark)))) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val center = androidx.compose.ui.geometry.Offset(size.width * .94f, size.height * .08f)
            repeat(6) { i ->
                drawCircle(Color.White.copy(alpha = .085f), size.height * (.32f + i * .12f),
                    center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            drawCircle(Color(0xFFEAC991), 4.dp.toPx(),
                androidx.compose.ui.geometry.Offset(size.width * .14f, size.height * .72f))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.etafaqna_wordmark), stringResource(R.string.app_name),
                tint = Color(0xFFFFF8E9), modifier = Modifier.height(84.dp).aspectRatio(1645f / 792f))
            Box(Modifier.size(42.dp, 2.dp).background(Color(0xFFEAC991), CircleShape))
            Text("عقودك ومستنداتك في مكان واحد", color = Color.White,
                fontFamily = TajawalFontFamily, fontSize = 16.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
fun TopBar(
    showSyncLabel: Boolean,
    isIdVerified: Boolean,
    remindersEnabled: Boolean,
    showBiometricLockAction: Boolean = false,
    onLockVaultClick: () -> Unit = {},
    onReminderClick: () -> Unit,
    onIdentityVerificationClick: () -> Unit,
    onSecurityCenterClick: () -> Unit = {},
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val badgeBg by animateColorAsState(
        targetValue = if (isIdVerified) palette.primaryTint else palette.secondaryTint,
        label = "verifyBadgeBg"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (isIdVerified) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "verifyBadgeScale"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
                if (showSyncLabel) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(end = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(palette.primaryDot)
                        )
                        Text(
                            text = stringResource(R.string.local_storage_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeBg,
                    border = BorderStroke(
                        1.dp,
                        if (isIdVerified) palette.primary.copy(alpha = 0.28f) else palette.secondary.copy(alpha = 0.38f)
                    ),
                    modifier = Modifier
                        .scale(if (animationsEnabled) badgeScale else 1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onIdentityVerificationClick)
                        .testTag("identity_verification_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isIdVerified) Icons.Rounded.Verified else Icons.Outlined.VerifiedUser,
                            contentDescription = stringResource(R.string.identity_verify_nav),
                            tint = if (isIdVerified) palette.primaryDark else palette.secondaryFg,
                            modifier = Modifier.size(16.dp)
                        )
                        if (showSyncLabel) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isIdVerified) {
                                    stringResource(R.string.identity_verified_badge)
                                } else {
                                    "توثيق"
                                },
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (isIdVerified) palette.primaryDark else palette.secondaryFg,
                                maxLines = 1
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (remindersEnabled) palette.primaryTint else palette.surface.copy(alpha = 0.92f),
                    border = BorderStroke(
                        1.dp,
                        if (remindersEnabled) palette.primary.copy(alpha = 0.3f) else palette.cardBorder
                    )
                ) {
                    IconButton(
                        onClick = onReminderClick,
                        modifier = Modifier
                            .size(44.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("reminder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = stringResource(R.string.enable_reminders),
                            tint = palette.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (showBiometricLockAction) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.primaryTint,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.3f))
                    ) {
                        IconButton(
                            onClick = onLockVaultClick,
                            modifier = Modifier
                                .size(44.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("lock_vault_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "قفل الأرشيف بالبصمة",
                                tint = palette.primaryDark,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.primaryTint,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.3f))
                ) {
                    IconButton(
                        onClick = onSecurityCenterClick,
                        modifier = Modifier
                            .size(44.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("security_center_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = "مركز الأمان والهوية",
                            tint = palette.primaryDark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BorderLine)
                ) {
                    IconButton(
                        onClick = onSignOutClick,
                        modifier = Modifier
                            .size(44.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(R.string.sign_out),
                            tint = InkMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
        }
        HorizontalDivider(color = InkPrimary.copy(alpha = 0.07f), thickness = 1.dp)
        if (BuildConfig.IS_STAGING_BUILD) {
            Surface(
                color = palette.secondaryTint,
                border = BorderStroke(1.dp, palette.secondary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("staging_build_banner")
            ) {
                Text(
                    text = "نسخة تجريبية  •  بيانات منفصلة عن التطبيق الأساسي",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = palette.secondaryFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
