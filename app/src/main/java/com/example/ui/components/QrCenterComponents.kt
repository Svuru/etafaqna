package com.example.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.net.Uri
import androidx.compose.material.icons.outlined.Description
import com.egycloud.secureid.model.AgreementAuthenticityProof
import com.egycloud.secureid.model.AuthenticityVerdict
import com.egycloud.secureid.model.AuthenticityVerificationReport
import com.egycloud.secureid.model.QrChallenge
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrConsumeValidationResult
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
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.delay

@Composable
fun DynamicQrChallengeDialog(
    challenge: QrChallenge,
    qrUri: String,
    qrBitmap: Bitmap?,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val purpose = challenge.purposeEnum ?: QrChallengePurpose.AGREEMENT_INVITATION

    var remainingSeconds by remember(challenge.challengeHash, challenge.expiresAtMs) {
        mutableIntStateOf(((challenge.expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0))
    }

    LaunchedEffect(challenge.challengeHash, challenge.expiresAtMs) {
        if (purpose != QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
            while (true) {
                val secs = ((challenge.expiresAtMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                remainingSeconds = secs
                if (secs <= 0) break
                delay(1000L)
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("qr_challenge_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCode2,
                            contentDescription = "رمز QR آمن",
                            tint = palette.primary
                        )
                        Text(
                            text = purpose.labelAr,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = InkPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = InkMuted)
                    }
                }

                if (qrBitmap != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, BorderLine)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "صورة رمز QR",
                            modifier = Modifier
                                .size(220.dp)
                                .padding(10.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (remainingSeconds > 0 || purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                        palette.primaryTint
                    } else {
                        NoticeAmberBg
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                            "رمز تحقق عام قابل للإلغاء · المرجع: ${challenge.authenticityRefCode ?: "—"}"
                        } else if (remainingSeconds > 0) {
                            "صالح لمدة $remainingSeconds ثانية · يُستخدم مرة واحدة فقط"
                        } else {
                            "انتهت صلاحية هذا الرمز — اضغط إعادة توليد لإنشاء رمز جديد"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (remainingSeconds > 0 || purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                            palette.primaryDark
                        } else {
                            NoticeAmberText
                        },
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("qr_challenge_countdown")
                    )
                }

                Text(
                    text = "لا يحتوي رمز QR على أي بيانات شخصية أو مفاتيح سرية؛ يتضمن فقط مؤشر تحدي مشفر منتهي الصلاحية.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkMuted,
                    lineHeight = 16.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, BorderLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = qrUri,
                            fontFamily = DmSansFontFamily,
                            fontSize = 11.sp,
                            color = InkDetails,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Etafaqna Secure QR", qrUri))
                                Toast.makeText(context, "تم نسخ رابط التحدي", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "نسخ رابط QR",
                                tint = palette.primary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRevoke,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("qr_revoke_button")
                    ) {
                        Text(
                            text = "إلغاء الرمز",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = OverdueColor
                        )
                    }
                    Button(
                        onClick = onRegenerate,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("qr_regenerate_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "توليد جديد",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SecureQrScannerDialog(
    onQrDetected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalAppPalette.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var manualInput by remember { mutableStateOf("") }
    var emittedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("qr_scanner_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = "ماسح QR",
                            tint = palette.primary
                        )
                        Text(
                            text = "مسح رمز QR / التحقق",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = InkPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = InkMuted)
                    }
                }

                if (!hasCameraPermission) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.softSurface,
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "للمسح بالكاميرا يلزم السماح بصلاحية الكاميرا، أو يمكنك لصق رابط QR أو رمز EC-... أدناه.",
                                fontFamily = TajawalFontFamily,
                                fontSize = 12.sp,
                                color = InkDetails
                            )
                            OutlinedButton(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = "تفعيل الكاميرا لمسح QR",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.primary
                                )
                            }
                        }
                    }
                } else {
                    val cameraController = remember {
                        LifecycleCameraController(context).apply {
                            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                        }
                    }
                    val barcodeScanner = remember {
                        BarcodeScanning.getClient(
                            BarcodeScannerOptions.Builder()
                                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                                .build()
                        )
                    }

                    DisposableEffect(lifecycleOwner) {
                        val mainExecutor = ContextCompat.getMainExecutor(context)
                        cameraController.setImageAnalysisAnalyzer(
                            mainExecutor,
                            MlKitAnalyzer(
                                listOf(barcodeScanner),
                                CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                                mainExecutor
                            ) { result ->
                                if (emittedOnce) return@MlKitAnalyzer
                                val firstValue = result.getValue(barcodeScanner)
                                    ?.firstOrNull()
                                    ?.rawValue
                                    ?.takeIf { it.isNotBlank() }
                                if (firstValue != null) {
                                    emittedOnce = true
                                    onQrDetected(firstValue)
                                }
                            }
                        )
                        cameraController.bindToLifecycle(lifecycleOwner)
                        onDispose {
                            cameraController.clearImageAnalysisAnalyzer()
                            barcodeScanner.close()
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply { controller = cameraController }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                HorizontalDivider(color = BorderLine)

                OutlinedTextField(
                    value = manualInput,
                    onValueChange = { manualInput = it },
                    label = {
                        Text(
                            text = "أو الصق رابط etafaqna://qr أو مرجع EC-...",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "EC-A1B2C3D4 أو etafaqna://qr?...",
                            fontFamily = DmSansFontFamily,
                            fontSize = 12.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = BorderLine
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_scanner_manual_input")
                )

                Button(
                    onClick = { onQrDetected(manualInput.trim()) },
                    enabled = manualInput.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("qr_scanner_manual_submit")
                ) {
                    Text(
                        text = "فحص الرمز ومتابعة التحقق",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun QrActionConfirmationDialog(
    validationResult: QrConsumeValidationResult.Valid,
    hasFreshAuth: Boolean,
    isBusy: Boolean,
    onRequestFreshAuthAndConsume: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val challenge = validationResult.challenge
    val purpose = validationResult.payload.purpose

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("qr_action_confirmation_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = palette.primary
                    )
                    Text(
                        text = "تأكيد تنفيذ تحدي QR",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, BorderLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "الغرض: ${purpose.labelAr}",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary
                        )
                        if (challenge.issuerDisplayName.isNotBlank()) {
                            Text(
                                text = "المُصدر: ${challenge.issuerDisplayName}",
                                fontFamily = TajawalFontFamily,
                                fontSize = 12.sp,
                                color = InkDetails
                            )
                        }
                        if (!challenge.targetContractId.isNullOrBlank()) {
                            Text(
                                text = "معرف الاتفاق: ${challenge.targetContractId}",
                                fontFamily = DmSansFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )
                        }
                        if (!challenge.targetInviteCode.isNullOrBlank()) {
                            Text(
                                text = "كود الدعوة: ${challenge.targetInviteCode}",
                                fontFamily = DmSansFontFamily,
                                fontSize = 12.sp,
                                color = palette.primaryDark
                            )
                        }
                    }
                }

                if (purpose.requiresFreshAuthToConsume) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (hasFreshAuth) palette.primaryTint else NoticeAmberBg,
                        border = BorderStroke(1.dp, if (hasFreshAuth) palette.primary.copy(alpha = 0.25f) else NoticeAmberBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (hasFreshAuth) Icons.Outlined.VerifiedUser else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (hasFreshAuth) palette.primaryDark else NoticeAmberText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (hasFreshAuth) {
                                    "تصريح مصادقة قوي من الخادم جاهز لتنفيذ هذا الإجراء الحساس."
                                } else {
                                    "يتطلب هذا الإجراء مصادقة قوية من الخادم (Passkey أو TOTP أو رمز استرداد) قبل الاعتماد."
                                },
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = if (hasFreshAuth) palette.primaryDark else NoticeAmberText
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                    }
                    Button(
                        onClick = onRequestFreshAuthAndConsume,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("qr_confirm_consume_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = if (purpose.requiresFreshAuthToConsume && !hasFreshAuth) {
                                "تحقق واعتماد"
                            } else {
                                "تأكيد وتنفيذ"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AgreementAuthenticityCheckerDialog(
    isBusy: Boolean,
    result: AgreementAuthenticityProof?,
    report: AuthenticityVerificationReport? = null,
    selectedDocumentName: String? = null,
    selectedDocumentSha256: String? = null,
    errorMessage: String?,
    onSelectDocument: (Uri, String) -> Unit = { _, _ -> },
    onClearDocument: () -> Unit = {},
    onVerifyRef: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    var refInput by remember(result?.refCode, report?.refCode) {
        mutableStateOf(report?.refCode?.takeIf { it.isNotBlank() } ?: result?.refCode ?: "")
    }
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onSelectDocument(uri, refInput)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("authenticity_checker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = "التحقق من وثوقية الاتفاق",
                            tint = palette.primary
                        )
                        Text(
                            text = "التحقق من وثوقية اتفاق",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = InkPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = InkMuted)
                    }
                }

                OutlinedTextField(
                    value = refInput,
                    onValueChange = { refInput = it },
                    label = {
                        Text("المرجع (EC-...) أو رابط التحقق", fontFamily = TajawalFontFamily, fontSize = 11.sp)
                    },
                    placeholder = {
                        Text("EC-A1B2-C3D4-E5F6", fontFamily = DmSansFontFamily, color = InkPlaceholder)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = BorderLine
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("authenticity_ref_input")
                )

                // Optional zero-permission Android Document Picker to compare a presented PDF's SHA-256
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, BorderLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "مطابقة ملف PDF مقدم (اختياري):",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = InkPrimary
                            )
                        }
                        if (!selectedDocumentName.isNullOrBlank() && !selectedDocumentSha256.isNullOrBlank()) {
                            Text(
                                text = "$selectedDocumentName · SHA-256: ${selectedDocumentSha256.take(16)}…",
                                fontFamily = DmSansFontFamily,
                                fontSize = 11.sp,
                                color = palette.primaryDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(
                                onClick = onClearDocument,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("إزالة الملف", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = OverdueColor)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("authenticity_pick_pdf_button")
                            ) {
                                Text(
                                    text = "اختيار ملف PDF للتحقق من التطابق",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = palette.primary
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { onVerifyRef(refInput) },
                    enabled = !isBusy && refInput.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("authenticity_verify_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "فحص شهادة الوثوقية",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = OverdueColor,
                        modifier = Modifier.testTag("authenticity_error_text")
                    )
                }

                val effectiveProof = report?.proof ?: result
                val verdict = report?.verdict ?: effectiveProof?.let {
                    if (it.revoked) AuthenticityVerdict.AGREEMENT_REVOKED else AuthenticityVerdict.RECORD_VERIFIED
                }

                if (verdict != null && verdict != AuthenticityVerdict.NOT_FOUND && verdict != AuthenticityVerdict.UNAVAILABLE_OFFLINE) {
                    val isTamperedOrDanger = verdict == AuthenticityVerdict.DOCUMENT_MISMATCH_TAMPERED ||
                        verdict == AuthenticityVerdict.AGREEMENT_REVOKED
                    val isWarning = verdict == AuthenticityVerdict.AGREEMENT_SUPERSEDED ||
                        verdict == AuthenticityVerdict.DOCUMENT_UNVERIFIED || verdict == AuthenticityVerdict.PARTIAL_SNAPSHOT_MATCH
                    val bgColor = when {
                        isTamperedOrDanger -> OverdueColor.copy(alpha = 0.1f)
                        isWarning -> NoticeAmberBg
                        else -> palette.primaryTint
                    }
                    val borderColor = when {
                        isTamperedOrDanger -> OverdueColor
                        isWarning -> NoticeAmberBorder
                        else -> palette.primary.copy(alpha = 0.35f)
                    }
                    val titleColor = when {
                        isTamperedOrDanger -> OverdueColor
                        isWarning -> NoticeAmberText
                        else -> palette.primaryDark
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("authenticity_verdict_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = verdict.labelAr,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = titleColor,
                                modifier = Modifier.testTag("authenticity_verdict_title")
                            )
                            if (!report?.detailAr.isNullOrBlank()) {
                                Text(
                                    text = report!!.detailAr,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkDetails
                                )
                            }
                            effectiveProof?.let { proof ->
                                Text(
                                    text = "العنوان: ${proof.agreementTitle}",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = InkPrimary
                                )
                                Text(
                                    text = "الإصدار: v${proof.version} · التوقيعات: ${proof.signatureCount} · الموافقات: ${proof.approvalCount}",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkDetails
                                )
                                Text(
                                    text = "بصمة العقد SHA-256: ${proof.snapshotHash.take(24)}…",
                                    fontFamily = DmSansFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted
                                )
                                proof.exportedPdfSha256?.takeIf { it.isNotBlank() }?.let { pdfHash ->
                                    Text(
                                        text = "بصمة PDF مبلّغ عنها (غير موثقة): ${pdfHash.take(24)}…",
                                        fontFamily = DmSansFontFamily,
                                        fontSize = 11.sp,
                                        color = InkMuted
                                    )
                                }
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("إغلاق", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        }
    }
}
