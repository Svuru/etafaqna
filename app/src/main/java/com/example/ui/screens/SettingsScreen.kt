package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppSettings
import com.example.data.AppThemePalette
import com.example.data.EncryptedPdfSyncStatus
import com.example.data.UserProfile
import com.example.security.BiometricCapability
import com.example.security.BiometricCapabilityStatus
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.paletteColorsFor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    userProfile: UserProfile?,
    remindersEnabled: Boolean,
    biometricCapability: BiometricCapability,
    encryptedPdfSyncStatus: EncryptedPdfSyncStatus = EncryptedPdfSyncStatus(),
    onSelectTheme: (AppThemePalette) -> Unit,
    onToggleAnimatedBackground: (Boolean) -> Unit,
    onToggleAnimations: (Boolean) -> Unit,
    onToggleDefaultFreshApproval: (Boolean) -> Unit,
    onToggleAutoPaymentReminders: (Boolean) -> Unit,
    onSelectPaymentReminderLeadDays: (Int) -> Unit,
    onToggleBiometricVault: (Boolean) -> Unit,
    onToggleBiometricLockOnBackground: (Boolean) -> Unit,
    onToggleBiometricProtectPrivateDocs: (Boolean) -> Unit,
    onToggleBiometricProtectSharedSpaces: (Boolean) -> Unit = {},
    onToggleAutoSyncEncryptedPdf: (Boolean) -> Unit = {},
    onSyncEncryptedPdfsNow: () -> Unit = {},
    onOpenBiometricDeviceEnroll: () -> Unit,
    onLockVaultNow: () -> Unit,
    onRequestReminders: () -> Unit,
    onOpenIdentityVerification: () -> Unit,
    onOpenSecurityCenter: () -> Unit = {},
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val palette = LocalAppPalette.current
    val firebaseUser = Firebase.auth.currentUser
    val displayName = userProfile?.displayName?.takeIf { it.isNotBlank() }
        ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
        ?: "مستخدم اتفقنا"
    val email = userProfile?.email?.takeIf { it.isNotBlank() }
        ?: firebaseUser?.email.orEmpty()
    val phoneStatusLabel = userProfile?.phoneDisplayLabelAr ?: "رقم الهاتف غير موثق"
    val hasPhone = userProfile?.hasVerifiedPhone == true

    AnimatedThemeBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = InkPrimary
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "رجوع",
                                tint = InkPrimary
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = palette.primary
                            )
                            Text(
                                text = "الإعدادات والمظاهر",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 780.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Account & Verification Status Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(palette.primary, palette.secondary)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 17.sp,
                                            color = InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (email.isNotBlank()) {
                                            Text(
                                                text = email,
                                                fontFamily = TajawalFontFamily,
                                                fontSize = 12.sp,
                                                color = InkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatusChip(
                                        icon = Icons.Rounded.PhoneAndroid,
                                        label = phoneStatusLabel,
                                        active = hasPhone,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusChip(
                                        icon = if (userProfile?.isIdVerified == true) Icons.Rounded.Verified else Icons.Outlined.VerifiedUser,
                                        label = if (userProfile?.isIdVerified == true) "فحص الهوية مكتمل" else "الهوية غير مفحوصة",
                                        active = userProfile?.isIdVerified == true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Button(
                                    onClick = onOpenSecurityCenter,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_security_center_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Security,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "مركز Egy Cloud Secure ID (Passkeys / 2FA / QR)",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }

                                OutlinedButton(
                                    onClick = onOpenIdentityVerification,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_identity_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.VerifiedUser,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "فحص الهوية والتقاط السيلفي محليًا",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.primary
                                    )
                                }
                            }
                        }
                    }

                    // 2. Happy Themes & Animated Backgrounds Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.secondaryTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ColorLens,
                                            contentDescription = null,
                                            tint = palette.secondaryFg,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "المظهر والألوان المبهجة",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "اختر لوحة الألوان المفضلة لتتلوّن بها الواجهة والخلفيات",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 12.sp,
                                            color = InkMuted
                                        )
                                    }
                                }

                                AnimatedContent(
                                    targetState = settings.themePalette,
                                    transitionSpec = {
                                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(180))
                                    },
                                    label = "active_theme_preview"
                                ) { activeTheme ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(
                                                        palette.previewGradientStart,
                                                        palette.previewGradientEnd
                                                    )
                                                )
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = "المظهر النشط: ${activeTheme.displayName}",
                                                        fontFamily = TajawalFontFamily,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 13.sp,
                                                        color = Color.White
                                                    )
                                                    Text(
                                                        text = activeTheme.tagline,
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 11.sp,
                                                        color = Color.White.copy(alpha = 0.9f)
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                listOf(palette.orbOne, palette.orbTwo, palette.orbThree).forEach { orb ->
                                                    Box(
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(orb)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(AppThemePalette.entries, key = { it.name }) { itemPalette ->
                                        ThemeSwatchCard(
                                            themePalette = itemPalette,
                                            selected = settings.themePalette == itemPalette,
                                            onClick = { onSelectTheme(itemPalette) }
                                        )
                                    }
                                }

                                HorizontalDivider(color = palette.cardBorder)

                                SettingsSwitchRow(
                                    icon = Icons.Rounded.Wallpaper,
                                    title = "خلفيات متدرجة ومتحركة",
                                    subtitle = "دوائر ألوان ناعمة تتحرك بانسجام في خلفية التطبيق",
                                    checked = settings.animatedBackgroundEnabled,
                                    onCheckedChange = onToggleAnimatedBackground,
                                    testTag = "toggle_animated_bg"
                                )

                                SettingsSwitchRow(
                                    icon = Icons.Rounded.Animation,
                                    title = "تأثيرات وحركات مبهجة",
                                    subtitle = "حركات ارتداد لطيفة على البطاقات والأزرار والرسوم التفاعلية",
                                    checked = settings.animationsEnabled,
                                    onCheckedChange = onToggleAnimations,
                                    testTag = "toggle_animations"
                                )
                            }
                        }
                    }

                    // 2b. Biometric Vault & Private Archive Security Card
                    item {
                        val bioReady = biometricCapability.status == BiometricCapabilityStatus.READY
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.primaryTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fingerprint,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "القفل البيومتري وحماية المستندات",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 16.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = biometricCapability.description,
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }

                                if (biometricCapability.status == BiometricCapabilityStatus.NOT_ENROLLED) {
                                    OutlinedButton(
                                        onClick = onOpenBiometricDeviceEnroll,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("settings_enroll_biometric_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fingerprint,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "إعداد البصمة أو قفل الجهاز الآن",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primary
                                        )
                                    }
                                }

                                SettingsSwitchRow(
                                    icon = Icons.Rounded.Lock,
                                    title = "قفل أرشيف العقود بالبصمة / الوجه",
                                    subtitle = if (bioReady) {
                                        "يطلب التحقق البيومتري عند فتح أرشيف العقود لحماية بياناتك"
                                    } else {
                                        "سيتفعل تلقائيًا بمجرد تسجيل بصمة أو رمز قفل على الجهاز"
                                    },
                                    checked = settings.biometricVaultEnabled && bioReady,
                                    enabled = bioReady,
                                    onCheckedChange = onToggleBiometricVault,
                                    testTag = "toggle_biometric_vault"
                                )

                                if (bioReady && settings.biometricVaultEnabled) {
                                    HorizontalDivider(color = palette.cardBorder)

                                    SettingsSwitchRow(
                                        icon = Icons.Outlined.Security,
                                        title = "قفل تلقائي عند مغادرة التطبيق",
                                        subtitle = "يعيد قفل الأرشيف تلقائيًا بعد الخروج من التطبيق لأكثر من ١٠ ثوانٍ",
                                        checked = settings.biometricLockOnBackground,
                                        onCheckedChange = onToggleBiometricLockOnBackground,
                                        testTag = "toggle_biometric_background_lock"
                                    )

                                    SettingsSwitchRow(
                                        icon = Icons.Rounded.Description,
                                        title = "حماية المستندات الخاصة وتصدير PDF",
                                        subtitle = "طلب تأكيد بالبصمة عند فتح المستندات المشتركة أو المرفقات أو تصدير PDF",
                                        checked = settings.biometricProtectPrivateDocs,
                                        onCheckedChange = onToggleBiometricProtectPrivateDocs,
                                        testTag = "toggle_biometric_private_docs"
                                    )

                                    SettingsSwitchRow(
                                        icon = Icons.Rounded.FolderShared,
                                        title = "حماية المساحات المشتركة بالبصمة",
                                        subtitle = "طلب التحقق بالبصمة أو الوجه قبل فتح مجلد المساحة المشتركة لأي شريك",
                                        checked = settings.biometricProtectSharedSpaces,
                                        onCheckedChange = onToggleBiometricProtectSharedSpaces,
                                        testTag = "toggle_biometric_shared_spaces"
                                    )

                                    OutlinedButton(
                                        onClick = onLockVaultNow,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("settings_lock_vault_now_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "قفل الأرشيف الآن واختبار البصمة",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = palette.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Notifications & Contract Defaults
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.primaryTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Security,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = "العقود والتنبيهات والأمان",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = InkPrimary
                                    )
                                }

                                SettingsSwitchRow(
                                    icon = Icons.Outlined.VerifiedUser,
                                    title = "اشتراط موافقة صريحة بمصادقة حديثة افتراضيًا",
                                    subtitle = "مطالبة الأطراف بمراجعة وتأكيد النسخة الحالية بمصادقة البصمة أو Passkey عند إنشاء عقد جديد",
                                    checked = settings.defaultRequireFreshApproval,
                                    onCheckedChange = onToggleDefaultFreshApproval,
                                    testTag = "toggle_default_fresh_approval"
                                )

                                HorizontalDivider(color = palette.cardBorder)

                                SettingsSwitchRow(
                                    icon = Icons.Outlined.NotificationsActive,
                                    title = "مراقبة مواعيد الدفع المشتركة تلقائيًا",
                                    subtitle = "تنبيه الطرفين في المساحة المشتركة تلقائيًا عند اقتراب موعد الاستحقاق",
                                    checked = settings.autoPaymentRemindersEnabled,
                                    onCheckedChange = onToggleAutoPaymentReminders,
                                    testTag = "toggle_auto_payment_reminders"
                                )

                                if (settings.autoPaymentRemindersEnabled) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "موعد بدء التذكير قبل الاستحقاق:",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = InkMuted
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(
                                                1 to "قبل يوم",
                                                3 to "قبل 3 أيام",
                                                7 to "قبل أسبوع"
                                            ).forEach { (days, label) ->
                                                FilterChip(
                                                    selected = settings.paymentReminderLeadDays == days,
                                                    onClick = { onSelectPaymentReminderLeadDays(days) },
                                                    label = {
                                                        Text(
                                                            text = label,
                                                            fontFamily = TajawalFontFamily,
                                                            fontSize = 12.sp
                                                        )
                                                    },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primaryTint,
                                                        selectedLabelColor = palette.primaryDark
                                                    ),
                                                    modifier = Modifier.testTag("reminder_lead_days_$days")
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = palette.cardBorder)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.NotificationsActive,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column {
                                            Text(
                                                text = "إشعارات الدعوات والمواعيد",
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = InkPrimary
                                            )
                                            Text(
                                                text = if (remindersEnabled) {
                                                    "مفعّلة — ستصلك إشعارات الدعوات الواردة ومواعيد السداد"
                                                } else {
                                                    "غير مفعّلة بعد — اضغط للتفعيل"
                                                },
                                                fontFamily = TajawalFontFamily,
                                                fontSize = 11.sp,
                                                color = InkMuted
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onRequestReminders,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier.testTag("settings_enable_notifications_button")
                                    ) {
                                        Text(
                                            text = if (remindersEnabled) "مفعّلة ✓" else "تفعيل",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = palette.primary
                                        )
                                    }
                                }

                                HorizontalDivider(color = palette.cardBorder)

                                SettingsSwitchRow(
                                    icon = Icons.Rounded.CloudSync,
                                    title = "المزامنة التلقائية لملفات PDF المشفّرة",
                                    subtitle = "تشفير مستندات PDF محليًا بـ AES-256-GCM قبل رفعها ومزامنتها تلقائيًا مع Firebase Storage",
                                    checked = settings.autoSyncEncryptedPdfToStorage,
                                    onCheckedChange = onToggleAutoSyncEncryptedPdf,
                                    testTag = "toggle_auto_sync_encrypted_pdf"
                                )

                                AnimatedVisibility(
                                    visible = settings.autoSyncEncryptedPdfToStorage ||
                                        encryptedPdfSyncStatus.pendingCount > 0 ||
                                        encryptedPdfSyncStatus.syncedCount > 0
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = palette.softSurface,
                                        border = BorderStroke(1.dp, palette.cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                StatusChip(
                                                    icon = Icons.Rounded.Lock,
                                                    label = "تشفير AES-256-GCM",
                                                    active = settings.autoSyncEncryptedPdfToStorage,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                val cloudLabel = when {
                                                    encryptedPdfSyncStatus.isSyncing -> "جاري المزامنة..."
                                                    encryptedPdfSyncStatus.pendingCount > 0 ->
                                                        "بانتظار الرفع: ${encryptedPdfSyncStatus.pendingCount}"
                                                    encryptedPdfSyncStatus.syncedCount > 0 ->
                                                        "متزامن: ${encryptedPdfSyncStatus.syncedCount} ملف"
                                                    settings.autoSyncEncryptedPdfToStorage -> "جاهز للمزامنة التلقائية"
                                                    else -> "المزامنة التلقائية متوقفة"
                                                }
                                                StatusChip(
                                                    icon = Icons.Rounded.CloudDone,
                                                    label = cloudLabel,
                                                    active = settings.autoSyncEncryptedPdfToStorage &&
                                                        encryptedPdfSyncStatus.pendingCount == 0,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }

                                            if (encryptedPdfSyncStatus.lastSyncedAtMs > 0L) {
                                                val formattedTime = java.text.SimpleDateFormat(
                                                    "yyyy-MM-dd HH:mm",
                                                    java.util.Locale.US
                                                ).format(java.util.Date(encryptedPdfSyncStatus.lastSyncedAtMs))
                                                Text(
                                                    text = "آخر مزامنة مشفّرة ناجحة: $formattedTime",
                                                    fontFamily = TajawalFontFamily,
                                                    fontSize = 11.sp,
                                                    color = InkMuted
                                                )
                                            }

                                            encryptedPdfSyncStatus.lastErrorMessage?.let { err ->
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = NoticeAmberBg,
                                                    border = BorderStroke(1.dp, NoticeAmberBorder),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = err,
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 11.sp,
                                                        color = NoticeAmberText,
                                                        lineHeight = 16.sp,
                                                        modifier = Modifier.padding(10.dp)
                                                    )
                                                }
                                            }

                                            if (settings.autoSyncEncryptedPdfToStorage) {
                                                OutlinedButton(
                                                    onClick = onSyncEncryptedPdfsNow,
                                                    enabled = !encryptedPdfSyncStatus.isSyncing &&
                                                        encryptedPdfSyncStatus.pendingCount > 0,
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("sync_encrypted_pdfs_now_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Sync,
                                                        contentDescription = null,
                                                        tint = if (!encryptedPdfSyncStatus.isSyncing &&
                                                            encryptedPdfSyncStatus.pendingCount > 0
                                                        ) palette.primary else InkMuted,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = when {
                                                            encryptedPdfSyncStatus.isSyncing -> "جاري تشفير ورفع الملفات..."
                                                            encryptedPdfSyncStatus.pendingCount > 0 ->
                                                                "مزامنة الملفات المعلّقة الآن (${encryptedPdfSyncStatus.pendingCount})"
                                                            else -> "جميع ملفات PDF المشفّرة متزامنة ✓"
                                                        },
                                                        fontFamily = TajawalFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = if (!encryptedPdfSyncStatus.isSyncing &&
                                                            encryptedPdfSyncStatus.pendingCount > 0
                                                        ) palette.primary else InkMuted
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Privacy & Sign Out
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NoticeAmberBg,
                            border = BorderStroke(1.dp, NoticeAmberBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "الأمان والخصوصية: حسابك محمي بتسجيل دخول Google مع منظومة Egy Cloud Secure ID (مفاتيح المرور/Keystore، المصادقة الثنائية TOTP، وتحديات QR المشفرة) دون أي تكلفة SMS أو واتساب. فحص الهوية يتم محليًا على جهازك فقط، وملفاتك في المساحات المشتركة مرتبطة ببصمة SHA-256 ومعزولة لعضوي المساحة فقط.",
                                fontFamily = TajawalFontFamily,
                                fontSize = 12.sp,
                                color = NoticeAmberText,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = onSignOut,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OverdueColor.copy(alpha = 0.12f),
                                contentColor = OverdueColor
                            ),
                            contentPadding = PaddingValues(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("settings_sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تسجيل الخروج من الحساب",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeSwatchCard(
    themePalette: AppThemePalette,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = paletteColorsFor(themePalette)
    val animationsEnabled = LocalAnimationsEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (animationsEnabled && selected) 1.03f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "swatch_scale"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.background,
        border = BorderStroke(
            width = if (selected) 2.2.dp else 1.dp,
            color = if (selected) colors.primary else colors.cardBorder
        ),
        shadowElevation = if (selected) 4.dp else 1.dp,
        modifier = Modifier
            .width(154.dp)
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("theme_option_${themePalette.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(colors.previewGradientStart, colors.previewGradientEnd)
                        )
                    )
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.BottomStart),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colors.orbOne)
                    )
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colors.orbTwo)
                    )
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colors.orbThree)
                    )
                }

                this@Column.AnimatedVisibility(
                    visible = selected,
                    enter = scaleIn() + fadeIn(),
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "مفعّل",
                            tint = colors.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = themePalette.displayName,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary,
                    maxLines = 1
                )
            }
            Text(
                text = themePalette.tagline,
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = InkMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) palette.primary else InkMuted,
                modifier = Modifier.size(22.dp)
            )
            Column {
                Text(
                    text = title,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (enabled) InkPrimary else InkMuted
                )
                Text(
                    text = subtitle,
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkMuted,
                    lineHeight = 16.sp
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.primary
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun StatusChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) palette.primaryTint else palette.softSurface,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) palette.primaryDark else InkMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = if (active) palette.primaryDark else InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
