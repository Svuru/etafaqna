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
    val rowModifier = if (onClick != null) {
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
    } else {
        modifier
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(markSize)
                .clip(
                    RoundedCornerShape(
                        topStart = 12.dp,
                        topEnd = 12.dp,
                        bottomStart = 12.dp,
                        bottomEnd = 4.dp
                    )
                )
                .background(
                    Brush.linearGradient(
                        colors = listOf(palette.primary, palette.primaryDot)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.brand_mark_letter),
                color = Color.White,
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (fontSize * 0.92f).sp,
                lineHeight = (fontSize * 0.92f).sp
            )
        }

        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = InkPrimary,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = fontSize.sp
                    )
                ) {
                    append(stringResource(R.string.app_name))
                }
                withStyle(
                    SpanStyle(
                        color = palette.secondary,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = fontSize.sp
                    )
                ) {
                    append(stringResource(R.string.brand_dot))
                }
            }
        )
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
    onSettingsClick: () -> Unit,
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BrandLogo(
                markSize = if (showSyncLabel) 34.dp else 30.dp,
                fontSize = if (showSyncLabel) 23 else 20
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    color = palette.tertiaryTint,
                    border = BorderStroke(1.dp, palette.tertiary.copy(alpha = 0.3f))
                ) {
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier
                            .size(44.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "الإعدادات والمظاهر",
                            tint = palette.tertiaryFg,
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
                    text = "نسخة اختبار معزولة — Staging (${BuildConfig.APPLICATION_ID})",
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
