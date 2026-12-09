package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egycloud.secureid.auth.AuthCore
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.model.CategoryProofState
import com.egycloud.secureid.model.HardwareKeyBacking
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.session.ServerStrongAuthGrant
import com.egycloud.secureid.session.StrongAuthGrantBinding
import com.example.ui.SecurityCenterUiState
import com.example.ui.SecurityCenterViewModel
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.components.SecurityAuditSeparatedSection
import com.example.ui.components.countAuditTiers
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.ToastDarkBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SecurityCenterScreen(
    state: SecurityCenterUiState,
    viewModel: SecurityCenterViewModel,
    onBack: () -> Unit,
    onOpenIdentityCheck: () -> Unit,
    onRequestStrongAuth: (
        title: String,
        subtitle: String,
        allowRecoveryCode: Boolean,
        binding: StrongAuthGrantBinding?,
        onGranted: (ServerStrongAuthGrant) -> Unit
    ) -> Unit = { _, _, _, _, _ -> }
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showPasskeyLabelDialog by remember { mutableStateOf(false) }
    var passkeyLabelInput by remember { mutableStateOf("") }
    var totpVerifyInput by remember { mutableStateOf("") }
    var recoveryVerifyInput by remember { mutableStateOf("") }
    var showRecoveryResetDialog by remember { mutableStateOf(false) }
    var recoveryResetPrimaryInput by remember { mutableStateOf("") }
    var recoveryResetSecondaryInput by remember { mutableStateOf("") }
    var renameTargetId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

    var showCategoriesExpanded by remember { mutableStateOf(false) }
    var showTotpRecoveryExpanded by remember { mutableStateOf(false) }
    var showSessionsExpanded by remember { mutableStateOf(false) }
    var showAuditPrivacyExpanded by remember { mutableStateOf(false) }

    val requireManageStrongAuthIfNeeded: (
        title: String,
        subtitle: String,
        targetId: String,
        onAuthorized: (String?) -> Unit
    ) -> Unit = { title, subtitle, targetId, onAuthorized ->
        if (state.isRpConfigured && state.hasActiveStrongFactor) {
            onRequestStrongAuth(
                title,
                subtitle,
                false,
                StrongAuthGrantBinding(
                    action = "CREDENTIAL_MANAGE",
                    targetId = targetId
                )
            ) { grant ->
                onAuthorized(grant.grantId)
            }
        } else {
            onAuthorized(null)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    AnimatedThemeBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        containerColor = ToastDarkBg,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(12.dp),
                        snackbarData = data
                    )
                }
            },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.surface.copy(alpha = 0.94f)
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("security_center_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "رجوع",
                                tint = InkPrimary
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "مركز Egy Cloud Secure ID",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                color = InkPrimary
                            )
                            Text(
                                text = state.verificationTier.labelAr,
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = palette.primaryDark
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (state.currentSessionRevokedRemotely) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NoticeAmberBg,
                            border = BorderStroke(1.dp, OverdueColor)
                        ) {
                            Text(
                                text = "تنبيه أمني: تم إنهاء هذه الجلسة عن بُعد. يُنصح بتسجيل الخروج وإعادة الدخول.",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = OverdueColor,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    val activeHoldUntil = state.recoveryHoldUntilMs?.takeIf { it > System.currentTimeMillis() }
                    if (activeHoldUntil != null) {
                        val holdUntilLabel = remember(activeHoldUntil) {
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(activeHoldUntil))
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NoticeAmberBg,
                            border = BorderStroke(1.dp, NoticeAmberBorder),
                            modifier = Modifier.fillMaxWidth().testTag("recovery_hold_banner")
                        ) {
                            Text(
                                text = "فترة تجميد أمني نشطة (24 ساعة) بعد إعادة تعيين عوامل الاسترداد: يُحظر اعتماد أو توقيع الاتفاقيات أو تحديات QR الحساسة حتى $holdUntilLabel.",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = NoticeAmberText,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Header summary & QR quick actions
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(shape = RoundedCornerShape(12.dp), color = palette.primaryTint) {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = "مستوى الأمان",
                                        tint = palette.primaryDark,
                                        modifier = Modifier.padding(10.dp).size(24.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.verificationTier.labelAr,
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "هوية أمان معيارية بتكلفة تشغيلية صفرية دون الاعتماد على رسائل SMS أو واتساب.",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 12.sp,
                                        color = InkDetails
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = viewModel::openQrScanner,
                                    shape = RoundedCornerShape(11.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(11.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("security_scan_qr_button")
                                ) {
                                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("مسح رمز QR", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.openAuthenticityChecker() },
                                    shape = RoundedCornerShape(11.dp),
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                                    contentPadding = PaddingValues(11.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("security_verify_authenticity_button")
                                ) {
                                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = palette.primary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("فحص وثوقية اتفاق", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.primary)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenIdentityCheck,
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("open_local_id_check_button")
                            ) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فحص مستند الهوية والتقاط السيلفي محليًا", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, color = palette.primary)
                            }
                        }
                    }

                    // 7 Strictly Separated Verification Categories (Progressive Disclosure)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCategoriesExpanded = !showCategoriesExpanded }
                                    .minimumInteractiveComponentSize(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "فئات التحقق السبع المستقلة",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = InkPrimary
                                    )
                                    val activeCount = state.categoryStatuses.count { it.state == CategoryProofState.VERIFIED }
                                    Text(
                                        text = "مفعّل $activeCount من ${state.categoryStatuses.size} · اضغط لعرض التفاصيل",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp,
                                        color = InkMuted
                                    )
                                }
                                Icon(
                                    imageVector = if (showCategoriesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showCategoriesExpanded) "إخفاء التفاصيل" else "عرض التفاصيل",
                                    tint = InkMuted
                                )
                            }

                            AnimatedVisibility(visible = showCategoriesExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "كل طبقة تثبت دورها فقط؛ ولا يُستخدم تسجيل Google أو البصمة بديلًا عن الهوية القانونية أو رقم الهاتف.",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp,
                                        color = InkMuted
                                    )

                            state.categoryStatuses.forEach { item ->
                                val badgeColor = when (item.state) {
                                    CategoryProofState.VERIFIED -> palette.primaryTint
                                    CategoryProofState.LOCAL_DEVICE_ONLY -> palette.secondaryTint
                                    CategoryProofState.REJECTED -> OverdueColor.copy(alpha = 0.12f)
                                    CategoryProofState.PENDING_REVIEW -> NoticeAmberBg
                                    else -> palette.softSurface
                                }
                                val badgeTextColor = when (item.state) {
                                    CategoryProofState.VERIFIED -> palette.primaryDark
                                    CategoryProofState.LOCAL_DEVICE_ONLY -> palette.secondaryFg
                                    CategoryProofState.REJECTED -> OverdueColor
                                    CategoryProofState.PENDING_REVIEW -> NoticeAmberText
                                    else -> InkMuted
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.softSurface,
                                    border = BorderStroke(1.dp, BorderLine),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("category_card_${item.category.name.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.category.titleAr,
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = InkPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(shape = RoundedCornerShape(8.dp), color = badgeColor) {
                                                Text(
                                                    text = item.state.badgeLabelAr,
                                                    fontFamily = TajawalFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = badgeTextColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.detailAr,
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkDetails
                                        )
                                    }
                                }
                            }
                                }
                            }
                        }
                    }

                    // Optional Phone Ownership Status
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhoneAndroid,
                                contentDescription = "حالة رقم الهاتف",
                                tint = palette.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ملكية رقم الهاتف (اختياري)",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = InkPrimary
                                )
                                Text(
                                    text = state.userProfile?.phoneDisplayLabelAr ?: AuthCore.UNVERIFIED_PHONE_LABEL_AR,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = if (state.userProfile?.hasVerifiedPhone == true) palette.primaryDark else InkMuted
                                )
                            }
                        }
                    }

                    // Passkeys & Local Keystore Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Key, contentDescription = null, tint = palette.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "مفاتيح المرور والأجهزة (Passkeys / Keystore)",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = state.passkeyMode.labelAr,
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp,
                                        color = if (state.passkeyMode == PasskeyMode.FIDO2_RP_CONFIGURED) {
                                            palette.primaryDark
                                        } else {
                                            NoticeAmberText
                                        }
                                    )
                                }
                            }

                            state.passkeys.filter { it.active }.forEach { cred ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.softSurface,
                                    border = BorderStroke(1.dp, BorderLine),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cred.label.ifBlank { cred.deviceName },
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = InkPrimary
                                            )
                                            val backingLabel = runCatching {
                                                HardwareKeyBacking.valueOf(cred.hardwareBacking).labelAr
                                            }.getOrDefault(cred.hardwareBacking)
                                            Text(
                                                text = "${cred.rpId} · ${cred.publicKeyFingerprint.take(12)}…",
                                                fontFamily = DmSansFontFamily,
                                                fontSize = 11.sp,
                                                color = InkMuted
                                            )
                                            Text(
                                                text = backingLabel,
                                                fontFamily = TajawalFontFamily,
                                                fontSize = 10.sp,
                                                color = palette.primaryDark
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                renameTargetId = cred.credentialId
                                                renameText = cred.label
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("تسمية", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = palette.primary)
                                        }
                                        IconButton(
                                            onClick = {
                                                if (!cred.credentialId.startsWith("lk_")) {
                                                    requireManageStrongAuthIfNeeded(
                                                        "تأكيد إلغاء مفتاح المرور",
                                                        "تحقق بعامل أمان قوي قبل إلغاء ${cred.label.ifBlank { "مفتاح المرور" }}",
                                                        cred.credentialId
                                                    ) { grantId ->
                                                        viewModel.revokePasskey(cred.credentialId, grantId)
                                                    }
                                                } else {
                                                    viewModel.revokePasskey(cred.credentialId)
                                                }
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "إلغاء المفتاح", tint = OverdueColor)
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    passkeyLabelInput = ""
                                    showPasskeyLabelDialog = true
                                },
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("enroll_passkey_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (state.passkeyMode == PasskeyMode.FIDO2_RP_CONFIGURED) {
                                        "إضافة Passkey (FIDO2)"
                                    } else {
                                        "إنشاء مفتاح Keystore محلي"
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // TOTP 2FA & Recovery Codes Card (auto-expands during setup or recovery code display)
                    val totpSectionOpen = showTotpRecoveryExpanded ||
                        !state.pendingTotpSecret.isNullOrBlank() ||
                        state.generatedRecoveryCodesSingleDisplay.isNotEmpty()
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showTotpRecoveryExpanded = !showTotpRecoveryExpanded }
                                    .minimumInteractiveComponentSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = palette.primary)
                                    Column {
                                        Text(
                                            text = "المصادقة الثنائية TOTP ورموز الاسترداد",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = if (state.totpEnabled) "TOTP مفعّل · متبقي ${state.recoveryState.remainingCount} رموز" else "إعداد TOTP وتوليد رموز استرداد",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (totpSectionOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (totpSectionOpen) "طي" else "توسيع",
                                    tint = InkMuted
                                )
                            }

                            AnimatedVisibility(visible = totpSectionOpen) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

                            val pendingSecret = state.pendingTotpSecret
                            if (!pendingSecret.isNullOrBlank()) {
                                Text(
                                    text = "امسح الرمز عبر تطبيق المصادقة (Google Authenticator / Aegis) ثم أدخل الرمز السداسي:",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = InkDetails
                                )
                                state.pendingTotpQrBitmap?.let { bmp ->
                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "QR لإعداد TOTP",
                                            modifier = Modifier.size(170.dp).background(Color.White)
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "المفتاح اليدوي: $pendingSecret",
                                        fontFamily = DmSansFontFamily,
                                        fontSize = 11.sp,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("TOTP Secret", pendingSecret))
                                            Toast.makeText(context, "تم نسخ مفتاح TOTP", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "نسخ مفتاح TOTP", tint = palette.primary)
                                    }
                                }
                                OutlinedTextField(
                                    value = totpVerifyInput,
                                    onValueChange = { totpVerifyInput = it.filter(Char::isDigit).take(6) },
                                    label = { Text("الرمز السداسي للتحقق", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = FieldBg,
                                        unfocusedContainerColor = FieldBg,
                                        focusedBorderColor = palette.primary,
                                        unfocusedBorderColor = BorderLine
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("totp_confirm_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            totpVerifyInput = ""
                                            viewModel.cancelTotpSetup()
                                        },
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                    ) {
                                        Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                                    }
                                    Button(
                                        onClick = { viewModel.confirmTotpSetup(totpVerifyInput) },
                                        enabled = totpVerifyInput.length == 6,
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White),
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("totp_confirm_button")
                                    ) {
                                        Text("تفعيل TOTP", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else if (state.totpEnabled) {
                                Text(
                                    text = if (state.totpServerBacked) {
                                        "المصادقة الثنائية TOTP مفعّلة ومحمية على الخادم (AES-256-GCM) ✓"
                                    } else {
                                        "سجل TOTP محلي قديم (متوقف أمنيًا — يلزم إعادة الإعداد عبر الخادم)"
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (state.totpServerBacked) palette.primaryDark else NoticeAmberText
                                )
                                if (state.totpServerBacked && state.isRpConfigured) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = totpVerifyInput,
                                            onValueChange = { totpVerifyInput = it.filter(Char::isDigit).take(6) },
                                            placeholder = { Text("رمز 6 أرقام للتحقق / التعطيل", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = InkPlaceholder) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = { viewModel.verifyCurrentTotp(totpVerifyInput) },
                                            enabled = totpVerifyInput.length == 6,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("تحقق", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                val hasFido2Active = state.passkeys.any {
                                    it.active && it.mode == PasskeyMode.FIDO2_RP_CONFIGURED.wireValue
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (state.totpServerBacked && totpVerifyInput.length < 6 && hasFido2Active) {
                                            onRequestStrongAuth(
                                                "تأكيد تعطيل المصادقة الثنائية TOTP",
                                                "تحقق بمفتاح المرور Passkey لإيقاف TOTP بأمان",
                                                false,
                                                StrongAuthGrantBinding(
                                                    action = "CREDENTIAL_MANAGE",
                                                    targetId = "totp_disable"
                                                )
                                            ) { grant ->
                                                viewModel.disableTotp("", grant.grantId)
                                            }
                                        } else {
                                            viewModel.disableTotp(totpVerifyInput)
                                        }
                                    },
                                    enabled = state.totpServerBacked && state.isRpConfigured && (totpVerifyInput.length == 6 || hasFido2Active),
                                    border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = when {
                                            !state.totpServerBacked -> "يتطلب تعطيل TOTP التفعيل الخادمي"
                                            hasFido2Active && totpVerifyInput.length < 6 -> "تعطيل TOTP (بالرمز أو Passkey)"
                                            else -> "تعطيل TOTP (يتطلب الرمز أعلاه)"
                                        },
                                        fontFamily = TajawalFontFamily,
                                        color = OverdueColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        requireManageStrongAuthIfNeeded(
                                            "تأكيد إعداد المصادقة الثنائية TOTP",
                                            "تحقق بعامل الأمان القوي الحالي قبل إعداد TOTP",
                                            "totp_setup"
                                        ) { grantId ->
                                            viewModel.beginTotpSetup(strongAuthGrantId = grantId)
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("begin_totp_setup_button")
                                ) {
                                    Text("إعداد المصادقة الثنائية TOTP (RFC 6238)", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, color = palette.primary)
                                }
                            }

                            HorizontalDivider(color = BorderLine)

                            Text(
                                text = "رموز الاسترداد الأحادية: متبقي ${state.recoveryState.remainingCount} من أصل ${state.recoveryState.totalGenerated}",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (state.recoveryState.lowSupplyWarning || state.recoveryState.exhausted) NoticeAmberText else InkPrimary
                            )
                            if (state.generatedRecoveryCodesSingleDisplay.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = NoticeAmberBg,
                                    border = BorderStroke(1.dp, NoticeAmberBorder),
                                    modifier = Modifier.fillMaxWidth().testTag("recovery_codes_single_display")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "احفظ هذه الرموز الآن في مكان آمن — تُعرض مرة واحدة فقط:",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = NoticeAmberText
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            state.generatedRecoveryCodesSingleDisplay.forEach { code ->
                                                Surface(shape = RoundedCornerShape(8.dp), color = Color.White, border = BorderStroke(1.dp, BorderLine)) {
                                                    Text(
                                                        text = code,
                                                        fontFamily = DmSansFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = InkPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(
                                                        ClipData.newPlainText(
                                                            "Etafaqna Recovery Codes",
                                                            state.generatedRecoveryCodesSingleDisplay.joinToString("\n")
                                                        )
                                                    )
                                                    Toast.makeText(context, "تم نسخ رموز الاسترداد", Toast.LENGTH_SHORT).show()
                                                }
                                            ) {
                                                Text("نسخ الكل", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                                            }
                                            TextButton(onClick = viewModel::dismissRecoveryCodesDisplay) {
                                                Text("تم الحفظ", fontFamily = TajawalFontFamily, color = InkMuted)
                                            }
                                        }
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        requireManageStrongAuthIfNeeded(
                                            "تأكيد توليد رموز استرداد جديدة",
                                            "تحقق بعامل الأمان القوي الحالي قبل استبدال رموز الاسترداد",
                                            "recovery_generate"
                                        ) { grantId ->
                                            viewModel.generateRecoveryCodes(grantId)
                                        }
                                    },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("generate_recovery_codes_button")
                                ) {
                                    Text("توليد 8 رموز", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, color = palette.primary)
                                }
                            }
                            if (state.recoveryState.remainingCount > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = recoveryVerifyInput,
                                        onValueChange = { recoveryVerifyInput = it },
                                        placeholder = { Text("استهلاك رمز استرداد", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = InkPlaceholder) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.consumeRecoveryCode(recoveryVerifyInput)
                                            recoveryVerifyInput = ""
                                        },
                                        enabled = recoveryVerifyInput.isNotBlank(),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("تحقق", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (state.isRpConfigured) {
                                    OutlinedButton(
                                        onClick = {
                                            recoveryResetPrimaryInput = ""
                                            recoveryResetSecondaryInput = ""
                                            showRecoveryResetDialog = true
                                        },
                                        enabled = !state.isBusy,
                                        border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("recovery_reset_factors_button")
                                    ) {
                                        Text(
                                            text = "إعادة تعيين عوامل الأمان برمزي استرداد (تجميد 24 ساعة)",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = OverdueColor
                                        )
                                    }
                                }
                            }
                                }
                            }
                        }
                    }

                    // Active Sessions & Cross-Device QR Authorization
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showSessionsExpanded = !showSessionsExpanded }
                                    .minimumInteractiveComponentSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Devices, contentDescription = null, tint = palette.primary)
                                    Column {
                                        Text(
                                            text = "الجلسات النشطة والتفويض عبر الأجهزة",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "نشطة: ${state.sessions.count { it.active }} جلسة",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (showSessionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showSessionsExpanded) "طي" else "توسيع",
                                    tint = InkMuted
                                )
                            }

                            AnimatedVisibility(visible = showSessionsExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.createQrChallenge(
                                            purpose = QrChallengePurpose.CROSS_DEVICE_SESSION_AUTH,
                                            targetSessionId = state.currentSessionId
                                        )
                                    },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("qr_cross_device_button")
                                ) {
                                    Text("QR تفويض جلسة", fontFamily = TajawalFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primary)
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.createQrChallenge(purpose = QrChallengePurpose.ACCOUNT_LINKING)
                                    },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("qr_account_linking_button")
                                ) {
                                    Text("QR ربط جهاز", fontFamily = TajawalFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primary)
                                }
                            }

                            state.sessions.take(6).forEach { sess ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.softSurface,
                                    border = BorderStroke(1.dp, BorderLine),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (sess.isCurrentDevice) "${sess.deviceLabel} (هذا الجهاز)" else sess.deviceLabel,
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = InkPrimary
                                            )
                                            Text(
                                                text = "${sess.authMethod} · ${if (sess.active) "نشطة" else "ملغاة"}",
                                                fontFamily = TajawalFontFamily,
                                                fontSize = 11.sp,
                                                color = if (sess.active) palette.primaryDark else OverdueColor
                                            )
                                        }
                                        if (sess.active && !sess.isCurrentDevice) {
                                            TextButton(
                                                onClick = { viewModel.revokeSession(sess.sessionId) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Text("إنهاء", fontFamily = TajawalFontFamily, color = OverdueColor, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                                }
                            }
                        }
                    }

                    // Privacy & Audit Log (Collapsible)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAuditPrivacyExpanded = !showAuditPrivacyExpanded }
                                    .minimumInteractiveComponentSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = palette.primary)
                                    Column {
                                        Text(
                                            text = "الخصوصية وسجلات الأمان",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = InkPrimary
                                        )
                                        val auditCounts = remember(state.auditEvents) {
                                            countAuditTiers(state.auditEvents.map { it.trustSource })
                                        }
                                        Text(
                                            text = "الاحتفاظ ${state.privacyConsent.retentionDays} يومًا · ${state.auditEvents.size} حدث (موثق: ${auditCounts.serverTrusted} · جهاز: ${auditCounts.clientReported} · قديم: ${auditCounts.legacyReadOnly})",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (showAuditPrivacyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showAuditPrivacyExpanded) "طي" else "توسيع",
                                    tint = InkMuted
                                )
                            }

                            AnimatedVisibility(visible = showAuditPrivacyExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.PrivacyTip, contentDescription = null, tint = palette.primary)
                                Text(
                                    text = "الخصوصية والاحتفاظ بسجلات الأمان (${state.privacyConsent.retentionDays} يومًا)",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = InkPrimary
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(30, 90, 180, 365).forEach { days ->
                                    val selected = state.privacyConsent.retentionDays == days
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.updateRetentionDays(days) },
                                        label = { Text("$days ي", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = palette.primaryTint,
                                            selectedLabelColor = palette.primaryDark
                                        ),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                }
                            }

                            if (!state.privacyConsent.consentAccepted) {
                                Button(
                                    onClick = { viewModel.acceptPrivacyConsent() },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                ) {
                                    Text("تأكيد سياسة الخصوصية", fontFamily = TajawalFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                text = "سجلات الأمان غير قابلة للحذف أو التعديل من الجهاز؛ تتم إدارة فترة الاحتفاظ خادميًا فقط.",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )

                            HorizontalDivider(color = BorderLine)

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.History, contentDescription = null, tint = palette.primary)
                                Text(
                                    text = "أحدث تنبيهات وسجلات الأمان (${state.auditEvents.size})",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = InkPrimary
                                )
                            }

                            SecurityAuditSeparatedSection(events = state.auditEvents)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showPasskeyLabelDialog) {
        AlertDialog(
            onDismissRequest = { showPasskeyLabelDialog = false },
            containerColor = palette.surface,
            title = { Text("تسمية مفتاح الجهاز", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = passkeyLabelInput,
                    onValueChange = { passkeyLabelInput = it },
                    placeholder = { Text("مثال: هاتفي الشخصي", fontFamily = TajawalFontFamily, color = InkPlaceholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosenLabel = passkeyLabelInput
                        showPasskeyLabelDialog = false
                        requireManageStrongAuthIfNeeded(
                            "تأكيد إضافة مفتاح مرور جديد",
                            "تحقق بعامل أمان قوي حالي قبل إضافة Passkey جديد",
                            "passkey_enroll"
                        ) { grantId ->
                            viewModel.enrollPasskey(context, chosenLabel, grantId)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                ) {
                    Text("حفظ وتسجيل", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasskeyLabelDialog = false }) {
                    Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }

    if (showRecoveryResetDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryResetDialog = false },
            containerColor = palette.surface,
            title = {
                Text(
                    "إعادة تعيين عوامل الأمان بالاسترداد",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = OverdueColor
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "يتطلب إلغاء جميع مفاتيح Passkey و TOTP رمزي استرداد مختلفين، مع تجميد توقيع واعتماد الاتفاقيات لمدة 24 ساعة.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkDetails
                    )
                    OutlinedTextField(
                        value = recoveryResetPrimaryInput,
                        onValueChange = { recoveryResetPrimaryInput = it },
                        label = { Text("رمز الاسترداد الأول", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("recovery_reset_primary_input")
                    )
                    OutlinedTextField(
                        value = recoveryResetSecondaryInput,
                        onValueChange = { recoveryResetSecondaryInput = it },
                        label = { Text("رمز الاسترداد الثاني (مختلف)", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("recovery_reset_secondary_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val c1 = recoveryResetPrimaryInput
                        val c2 = recoveryResetSecondaryInput
                        showRecoveryResetDialog = false
                        viewModel.resetFactorsWithTwoRecoveryCodes(c1, c2)
                    },
                    enabled = recoveryResetPrimaryInput.isNotBlank() && recoveryResetSecondaryInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = OverdueColor, contentColor = Color.White),
                    modifier = Modifier.testTag("recovery_reset_confirm_button")
                ) {
                    Text("إلغاء العوامل وتفعيل تجميد 24 ساعة", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecoveryResetDialog = false }) {
                    Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }

    renameTargetId?.let { targetCredId ->
        AlertDialog(
            onDismissRequest = { renameTargetId = null },
            containerColor = palette.surface,
            title = { Text("إعادة تسمية المفتاح", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renamePasskey(targetCredId, renameText)
                        renameTargetId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White)
                ) {
                    Text("حفظ", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetId = null }) {
                    Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }
}
