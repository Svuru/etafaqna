package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.egycloud.secureid.identity.EgyptianNationalIdParser
import com.egycloud.secureid.identity.IdentityVerificationManager
import com.egycloud.secureid.model.IdDocumentType
import com.egycloud.secureid.model.IdentityQualityEvaluation
import com.egycloud.secureid.model.IdentityReviewStatus
import com.egycloud.secureid.model.IdentityValidationResult
import com.example.R
import com.example.data.ContractRepository
import com.example.data.UserProfile
import com.example.ocr.ArabicOcrEngine
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.components.DocumentScannerDialog
import com.example.ui.components.DocumentScannerMode
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.GreenDark
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.GreenTintBadge
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.util.CryptoAndPdfUtils
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentityVerificationScreen(
    currentUserId: String,
    userProfile: UserProfile?,
    repository: ContractRepository,
    identityVerificationManager: IdentityVerificationManager = remember { IdentityVerificationManager() },
    onOpenSecurityCenter: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val egyptIdParser = remember(identityVerificationManager) {
        EgyptianNationalIdParser(identityVerificationManager)
    }

    var consentAccepted by remember { mutableStateOf(false) }
    var currentStep by remember { mutableIntStateOf(0) } // 0=Consent, 1=ID Photos, 2=Local Selfie Check
    var selectedDocType by remember { mutableStateOf(IdDocumentType.EGYPT_NATIONAL_ID) }
    var manualDocNumber by remember { mutableStateOf("") }
    var extractedFullName by remember { mutableStateOf("") }
    var extractedAddress by remember { mutableStateOf("") }
    var extractedDob by remember { mutableStateOf("") }
    var extractedExpiry by remember { mutableStateOf("") }
    var hasOcrAutofill by remember { mutableStateOf(false) }
    var frontIdFile by remember { mutableStateOf<File?>(null) }
    var backIdFile by remember { mutableStateOf<File?>(null) }
    var frontIdFaceOk by remember { mutableStateOf(false) }
    var frontIdTextChars by remember { mutableIntStateOf(0) }
    var backIdTextChars by remember { mutableIntStateOf(0) }
    var frontOcrText by remember { mutableStateOf("") }
    var backOcrText by remember { mutableStateOf("") }
    var frontQuality by remember { mutableStateOf<IdentityQualityEvaluation?>(null) }
    var backQuality by remember { mutableStateOf<IdentityQualityEvaluation?>(null) }
    var lastValidationResult by remember { mutableStateOf<IdentityValidationResult?>(null) }

    var liveFaceDetected by remember { mutableStateOf(false) }
    var livenessPassed by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var pendingCaptureTarget by remember { mutableStateOf("front") }
    var showIdScannerDialog by remember { mutableStateOf(false) }

    val analyzeScannedIdBitmap: (android.graphics.Bitmap, String) -> Unit = { scannedBmp, target ->
        isProcessing = true
        statusMessage = null
        scope.launch {
            val tempDir = File(context.cacheDir, "id_verify").apply { mkdirs() }
            val tempFile = File(tempDir, "id_${target}_${System.currentTimeMillis()}.jpg")
            val analysisResult = withContext(Dispatchers.IO) {
                runCatching {
                    java.io.FileOutputStream(tempFile).use { out ->
                        scannedBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    val qualityEval = identityVerificationManager.evaluateBitmapQuality(scannedBmp)
                    val inputImage = InputImage.fromBitmap(scannedBmp, 0)
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    val latinText = runCatching { recognizer.process(inputImage).await().text }.getOrDefault("")
                    val arabicText = ArabicOcrEngine.extractArabicText(context, scannedBmp)
                    val fullText = ArabicOcrEngine.mergeLatinAndArabicOcr(latinText, arabicText).orEmpty()
                    val charCount = fullText.replace(Regex("\\s+"), "").length

                    val faceOk = if (target == "front") {
                        val faceOpts = FaceDetectorOptions.Builder()
                            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                            .build()
                        val detector = FaceDetection.getClient(faceOpts)
                        val faces = detector.process(inputImage).await()
                        faces.isNotEmpty()
                    } else {
                        true
                    }
                    Triple(Pair(charCount, fullText), faceOk, qualityEval)
                }
            }
            isProcessing = false
            if (analysisResult.isSuccess) {
                val (textPair, faceOk, qualityEval) = analysisResult.getOrThrow()
                val (chars, fullText) = textPair
                if (target == "front") {
                    frontIdFile?.delete()
                    frontIdFile = tempFile
                    frontIdTextChars = chars
                    frontOcrText = fullText
                    frontIdFaceOk = faceOk
                    frontQuality = qualityEval
                    if (!qualityEval.acceptable) {
                        statusMessage = qualityEval.failureReasonAr
                    } else if (!faceOk) {
                        statusMessage = "لم نتمكن من رؤية الوجه بوضوح على البطاقة. يمكنك إعادة التصوير بإضاءة أفضل."
                    }
                } else {
                    backIdFile?.delete()
                    backIdFile = tempFile
                    backIdTextChars = chars
                    backOcrText = fullText
                    backQuality = qualityEval
                    if (!qualityEval.acceptable) {
                        statusMessage = qualityEval.failureReasonAr
                    }
                }

                if (selectedDocType == IdDocumentType.EGYPT_NATIONAL_ID) {
                    val parsed = egyptIdParser.parse(
                        frontOcrText = if (target == "front") fullText else frontOcrText,
                        backOcrText = if (target == "back") fullText else backOcrText
                    )
                    if (parsed.hasAnyExtractedField) {
                        hasOcrAutofill = true
                        if (manualDocNumber.isBlank() && !parsed.nationalId14.isNullOrBlank()) {
                            manualDocNumber = parsed.nationalId14
                        }
                        if (extractedFullName.isBlank() && !parsed.fullNameArabic.isNullOrBlank()) {
                            extractedFullName = parsed.fullNameArabic
                        }
                        if (extractedAddress.isBlank() && !parsed.addressArabic.isNullOrBlank()) {
                            extractedAddress = parsed.addressArabic
                        }
                        if (extractedDob.isBlank() && !parsed.dobIso.isNullOrBlank()) {
                            extractedDob = parsed.dobIso
                        }
                        if (extractedExpiry.isBlank() && !parsed.expiryIso.isNullOrBlank()) {
                            extractedExpiry = parsed.expiryIso
                        }
                    }
                }
            } else {
                tempFile.delete()
                statusMessage = analysisResult.exceptionOrNull()?.localizedMessage ?: "تعذر فحص صورة البطاقة."
            }
        }
    }

    val startIdCapture: (String) -> Unit = { target ->
        pendingCaptureTarget = target
        showIdScannerDialog = true
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            statusMessage = "يلزم السماح بالكاميرا لإجراء فحص الهوية والتقاط السيلفي."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            frontIdFile?.delete()
            backIdFile?.delete()
        }
    }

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
                            .testTag("verification_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.verification_back),
                            tint = InkPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "فحص الهوية محليًا (Secure ID)",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Honest Secure ID separation banner (Google Auth / Passkey / Optional Phone != Legal ID)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Security, contentDescription = null, tint = GreenPrimary)
                            Text(
                                text = "حالة طبقات Egy Cloud Secure ID",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = InkPrimary
                            )
                        }
                        Text(
                            text = "حالة الهاتف الاختيارية: ${userProfile?.phoneDisplayLabelAr ?: "رقم الهاتف غير موثق"}",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkMuted
                        )
                        Text(
                            text = "حالة فحص الهوية الحالي: ${userProfile?.identityReviewStatusEnum?.labelAr ?: IdentityReviewStatus.UNVERIFIED.labelAr}",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = GreenDark
                        )
                        OutlinedButton(
                            onClick = onOpenSecurityCenter,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("identity_open_security_center_button")
                        ) {
                            Text(
                                text = "إدارة Passkeys و TOTP ورموز QR في مركز الأمان",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = GreenPrimary
                            )
                        }
                    }
                }

                if (userProfile?.isIdVerified == true ||
                    userProfile?.identityReviewStatusEnum == IdentityReviewStatus.PENDING_REVIEW ||
                    userProfile?.identityReviewStatusEnum == IdentityReviewStatus.REJECTED
                ) {
                    VerifiedStatusCard(
                        reviewStatus = userProfile.identityReviewStatusEnum,
                        reviewNote = userProfile.identityReviewNote,
                        proofHash = userProfile.verificationIdHash.orEmpty(),
                        isBusy = isProcessing,
                        onClearProof = {
                            isProcessing = true
                            scope.launch {
                                val res = repository.clearVerificationProof()
                                isProcessing = false
                                statusMessage = if (res.isSuccess) {
                                    "تم حذف نتيجة فحص الهوية من ملفك الشخصي."
                                } else {
                                    "تعذر حذف بيانات الفحص."
                                }
                            }
                        }
                    )
                }

                when (currentStep) {
                    0 -> ConsentAndPrivacyStep(
                        consentAccepted = consentAccepted,
                        onConsentChange = { consentAccepted = it },
                        onContinue = {
                            if (!hasCameraPermission) {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                            currentStep = 1
                        }
                    )

                    1 -> IdCaptureStep(
                        hasCameraPermission = hasCameraPermission,
                        selectedDocType = selectedDocType,
                        manualDocNumber = manualDocNumber,
                        extractedFullName = extractedFullName,
                        extractedAddress = extractedAddress,
                        extractedDob = extractedDob,
                        extractedExpiry = extractedExpiry,
                        hasOcrAutofill = hasOcrAutofill,
                        onDocTypeSelected = { selectedDocType = it },
                        onManualDocNumberChange = { manualDocNumber = it },
                        onExtractedFullNameChange = { extractedFullName = it },
                        onExtractedAddressChange = { extractedAddress = it },
                        onExtractedDobChange = { extractedDob = it },
                        onExtractedExpiryChange = { extractedExpiry = it },
                        frontCaptured = frontIdFile != null,
                        frontFaceOk = frontIdFaceOk,
                        frontChars = frontIdTextChars,
                        frontQuality = frontQuality,
                        backCaptured = backIdFile != null,
                        backChars = backIdTextChars,
                        backQuality = backQuality,
                        isProcessing = isProcessing,
                        onRequestCameraPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onCaptureFront = { startIdCapture("front") },
                        onCaptureBack = { startIdCapture("back") },
                        onProceedToSelfie = { currentStep = 2 },
                        onBackStep = { currentStep = 0 }
                    )

                    2 -> LiveSelfieLivenessStep(
                        hasCameraPermission = hasCameraPermission,
                        liveFaceDetected = liveFaceDetected,
                        livenessPassed = livenessPassed,
                        isSaving = isProcessing,
                        onRequestCameraPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onFaceStateChanged = { faceDetected, liveness ->
                            liveFaceDetected = faceDetected
                            if (liveness) livenessPassed = true
                        },
                        onCompleteVerification = {
                            isProcessing = true
                            scope.launch {
                                val chosenQuality = frontQuality ?: backQuality
                                val combinedOcrWithUserEdits = listOf(
                                    frontOcrText,
                                    backOcrText,
                                    extractedExpiry
                                ).filter { it.isNotBlank() }.joinToString("\n")

                                val validation = identityVerificationManager.validateIdentityDocument(
                                    docType = selectedDocType,
                                    ocrText = combinedOcrWithUserEdits,
                                    manualIdNumberInput = manualDocNumber,
                                    faceMatched = frontIdFaceOk && livenessPassed,
                                    quality = chosenQuality,
                                    selfDigestToIgnore = userProfile?.identityDocumentDigest
                                )
                                lastValidationResult = validation

                                val proofInput = listOf(
                                    currentUserId,
                                    selectedDocType.wireValue,
                                    "frontChars=$frontIdTextChars",
                                    "frontFace=$frontIdFaceOk",
                                    "backChars=$backIdTextChars",
                                    "selfiePose=$livenessPassed",
                                    "status=${validation.recommendedStatus.wireValue}",
                                    "ts=${System.currentTimeMillis()}"
                                ).joinToString("|")
                                val proofHash = CryptoAndPdfUtils.sha256Hex(proofInput)

                                // Purge sensitive ID image files from cache immediately
                                frontIdFile?.delete()
                                backIdFile?.delete()
                                frontIdFile = null
                                backIdFile = null

                                val res = repository.saveVerificationProof(
                                    proofHash = proofHash,
                                    status = validation.recommendedStatus,
                                    docType = selectedDocType,
                                    documentDigest = validation.documentDigestHash,
                                    reviewNote = validation.summaryAr,
                                    isExpired = validation.isExpired,
                                    qualityAcceptable = chosenQuality?.acceptable ?: true,
                                    faceSelfieChecked = frontIdFaceOk && livenessPassed,
                                    maskedNumber = validation.normalizedNumberMasked
                                )
                                isProcessing = false
                                if (res.isSuccess) {
                                    currentStep = 0
                                    statusMessage = validation.summaryAr
                                } else {
                                    statusMessage = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ نتيجة الفحص."
                                }
                            }
                        },
                        onBackStep = { currentStep = 1 }
                    )
                }

                lastValidationResult?.let { validation ->
                    if (validation.suspiciousIndicators.isNotEmpty() || validation.extractedDobIso != null || validation.extractedExpiryIso != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (validation.recommendedStatus == IdentityReviewStatus.REJECTED) {
                                OverdueColor.copy(alpha = 0.08f)
                            } else {
                                SoftSurface
                            },
                            border = BorderStroke(1.dp, BorderLine),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                validation.normalizedNumberMasked?.let {
                                    Text("رقم مستخرج (مقنّع): $it", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = InkPrimary)
                                }
                                validation.extractedDobIso?.let {
                                    Text("تاريخ الميلاد المستخرج: $it", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = InkDetails)
                                }
                                validation.extractedExpiryIso?.let {
                                    Text("تاريخ الانتهاء المرصود: $it", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = InkDetails)
                                }
                                validation.suspiciousIndicators.forEach { ind ->
                                    Text("• $ind", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = OverdueColor)
                                }
                            }
                        }
                    }
                }

                statusMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = GreenTintBadge,
                        border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = msg,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = GreenDark,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NoticeAmberBg,
                    border = BorderStroke(1.dp, NoticeAmberBorder)
                ) {
                    Text(
                        text = "تنبيه قانوني ودقة تقنية: يتم الفحص محليًا على جهازك فقط عبر ML Kit ومحرك Tesseract (البيانات العربية ara.traineddata) دون رفع صور البطاقة أو السيلفي لأي خادم خارجي. قد تحتوي القراءة الآلية للنصوص العربية على أخطاء؛ يرجى مراجعة وتصحيح الحقول المستخرجة. كما يقتصر فحص الكاميرا على رصد تموضع الوجه وحركة العين/الرأس داخل الإطار فقط، ولا يمنع الصور المطبوعة أو التزييف العميق ولا يجري مطابقة بيومترية 1:1، ولا يمثل توثيقًا حكوميًا رسميًا (eKYC) أو توقيعًا مؤهلًا (QES).",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = NoticeAmberText,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

    if (showIdScannerDialog) {
        DocumentScannerDialog(
            initialTitle = if (pendingCaptureTarget == "front") "الوجه الأمامي للهوية" else "الوجه الخلفي للهوية",
            initialMode = DocumentScannerMode.ID_CARD,
            showTitleInput = false,
            saveButtonLabel = if (pendingCaptureTarget == "front") {
                "اعتماد وفحص الوجه الأمامي"
            } else {
                "اعتماد وفحص الوجه الخلفي"
            },
            onDismiss = { showIdScannerDialog = false },
            onBitmapScanned = { scannedBmp ->
                val target = pendingCaptureTarget
                showIdScannerDialog = false
                analyzeScannedIdBitmap(scannedBmp, target)
            },
            onDocumentScanned = { _, _ ->
                showIdScannerDialog = false
            }
        )
    }
}


@Composable
private fun VerifiedStatusCard(
    reviewStatus: IdentityReviewStatus,
    reviewNote: String?,
    proofHash: String,
    isBusy: Boolean,
    onClearProof: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (reviewStatus == IdentityReviewStatus.REJECTED) {
            OverdueColor.copy(alpha = 0.1f)
        } else {
            GreenTintBadge
        },
        border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = GreenDark,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = reviewStatus.labelAr,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = GreenDark
                )
            }
            if (!reviewNote.isNullOrBlank()) {
                Text(
                    text = reviewNote,
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkDetails
                )
            }
            if (proofHash.isNotBlank()) {
                Text(
                    text = "بصمة التحقق: ${proofHash.take(28)}...",
                    fontFamily = DmSansFontFamily,
                    fontSize = 11.sp,
                    color = GreenDark
                )
            }
            OutlinedButton(
                onClick = onClearProof,
                enabled = !isBusy,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.4f)),
                modifier = Modifier.testTag("clear_verification_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = OverdueColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "حذف بيانات الفحص",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = OverdueColor
                )
            }
        }
    }
}

@Composable
private fun ConsentAndPrivacyStep(
    consentAccepted: Boolean,
    onConsentChange: (Boolean) -> Unit,
    onContinue: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PrivacyTip,
                    contentDescription = null,
                    tint = GreenPrimary
                )
                Text(
                    text = "1. الموافقة والخصوصية قبل التصوير",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = InkPrimary
                )
            }

            Text(
                text = "• تصوير الوجه الأمامي والخلفي للهوية واستخراج الحقول العربية محليًا على جهازك (مع مراجعتك لها).\n• التقاط سيلفي محلي مع فحص تموضع الوجه فقط (لا يمنع الصور أو التزييف العميق ولا يجري مطابقة بيومترية 1:1).\n• حذف صور الهوية فورًا من الذاكرة المؤقتة، وحفظ نتيجة الفحص وبصمة SHA-256 فقط.",
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkDetails,
                lineHeight = 22.sp
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = consentAccepted,
                    onCheckedChange = onConsentChange,
                    colors = CheckboxDefaults.colors(checkedColor = GreenPrimary),
                    modifier = Modifier.testTag("verification_consent_checkbox")
                )
                Text(
                    text = "أوافق صراحةً على إجراء الفحص على جهازي وحفظ بصمة التحقق فقط.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkPrimary
                )
            }

            Button(
                onClick = onContinue,
                enabled = consentAccepted,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenPrimary,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("start_id_verification_button")
            ) {
                Text(
                    text = "متابعة لتصوير الهوية",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun IdCaptureStep(
    hasCameraPermission: Boolean,
    selectedDocType: IdDocumentType,
    manualDocNumber: String,
    extractedFullName: String,
    extractedAddress: String,
    extractedDob: String,
    extractedExpiry: String,
    hasOcrAutofill: Boolean,
    onDocTypeSelected: (IdDocumentType) -> Unit,
    onManualDocNumberChange: (String) -> Unit,
    onExtractedFullNameChange: (String) -> Unit,
    onExtractedAddressChange: (String) -> Unit,
    onExtractedDobChange: (String) -> Unit,
    onExtractedExpiryChange: (String) -> Unit,
    frontCaptured: Boolean,
    frontFaceOk: Boolean,
    frontChars: Int,
    frontQuality: IdentityQualityEvaluation?,
    backCaptured: Boolean,
    backChars: Int,
    backQuality: IdentityQualityEvaluation?,
    isProcessing: Boolean,
    onRequestCameraPermission: () -> Unit,
    onCaptureFront: () -> Unit,
    onCaptureBack: () -> Unit,
    onProceedToSelfie: () -> Unit,
    onBackStep: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = GreenPrimary
                )
                Text(
                    text = "2. نوع الوثيقة وتصوير الوجهين",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = InkPrimary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IdDocumentType.entries.forEach { docType ->
                    val selected = docType == selectedDocType
                    FilterChip(
                        selected = selected,
                        onClick = { onDocTypeSelected(docType) },
                        label = {
                            Text(
                                text = when (docType) {
                                    IdDocumentType.EGYPT_NATIONAL_ID -> "بطاقة مصرية"
                                    IdDocumentType.PASSPORT -> "جواز سفر"
                                    IdDocumentType.OTHER_ID -> "هوية أخرى"
                                },
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GreenTintBadge,
                            selectedLabelColor = GreenDark
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            OutlinedTextField(
                value = manualDocNumber,
                onValueChange = onManualDocNumberChange,
                label = {
                    Text(
                        text = if (selectedDocType == IdDocumentType.EGYPT_NATIONAL_ID) {
                            "الرقم القومي (14 رقمًا — يُحفظ كبصمة مشفرة محلية فقط)"
                        } else {
                            "رقم الوثيقة (اختياري للمطابقة)"
                        },
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FieldBg,
                    unfocusedContainerColor = FieldBg,
                    focusedBorderColor = GreenPrimary,
                    unfocusedBorderColor = BorderLine
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("identity_doc_number_input")
            )

            if (hasOcrAutofill || frontCaptured || backCaptured) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NoticeAmberBg,
                    border = BorderStroke(1.dp, NoticeAmberBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "مستخرج آليًا عبر OCR — يرجى المراجعة (ليس توثيقًا حكوميًا)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = NoticeAmberText
                        )
                        OutlinedTextField(
                            value = extractedFullName,
                            onValueChange = onExtractedFullNameChange,
                            label = { Text("الاسم المستخرج (قابل للتعديل)", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = CardWhite,
                                unfocusedContainerColor = CardWhite,
                                focusedBorderColor = GreenPrimary,
                                unfocusedBorderColor = BorderLine
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("ocr_extracted_fullname_input")
                        )
                        OutlinedTextField(
                            value = extractedAddress,
                            onValueChange = onExtractedAddressChange,
                            label = { Text("العنوان المستخرج (قابل للتعديل)", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = CardWhite,
                                unfocusedContainerColor = CardWhite,
                                focusedBorderColor = GreenPrimary,
                                unfocusedBorderColor = BorderLine
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("ocr_extracted_address_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = extractedDob,
                                onValueChange = onExtractedDobChange,
                                label = { Text("تاريخ الميلاد", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = CardWhite,
                                    unfocusedContainerColor = CardWhite,
                                    focusedBorderColor = GreenPrimary,
                                    unfocusedBorderColor = BorderLine
                                ),
                                modifier = Modifier.weight(1f).testTag("ocr_extracted_dob_input")
                            )
                            OutlinedTextField(
                                value = extractedExpiry,
                                onValueChange = onExtractedExpiryChange,
                                label = { Text("تاريخ الانتهاء", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = CardWhite,
                                    unfocusedContainerColor = CardWhite,
                                    focusedBorderColor = GreenPrimary,
                                    unfocusedBorderColor = BorderLine
                                ),
                                modifier = Modifier.weight(1f).testTag("ocr_extracted_expiry_input")
                            )
                        }
                    }
                }
            }

            if (!hasCameraPermission) {
                OutlinedButton(
                    onClick = onRequestCameraPermission,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "السماح باستخدام الكاميرا",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = GreenPrimary
                    )
                }
            }

            if (isProcessing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = GreenPrimary, strokeWidth = 2.dp)
                    Text(
                        text = "جارٍ فحص الجودة و OCR واكتشاف الوجه على جهازك...",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkMuted
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SoftSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الوجه الأمامي للهوية",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = if (frontCaptured) {
                                "تم الالتقاط · وجه: ${if (frontFaceOk) "ظاهر" else "غير واضح"} · نصوص مقروءة: $frontChars حرف"
                            } else {
                                "صوّر الوجه الأمامي في إضاءة واضحة"
                            },
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = if (frontCaptured && frontFaceOk) GreenDark else InkMuted
                        )
                    }
                    OutlinedButton(
                        onClick = { if (hasCameraPermission) onCaptureFront() else onRequestCameraPermission() },
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("capture_front_id_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (frontCaptured) "إعادة" else "تصوير",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SoftSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الوجه الخلفي للهوية",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = if (backCaptured) {
                                "تم الالتقاط · نصوص مقروءة: $backChars حرف"
                            } else {
                                "صوّر الوجه الخلفي للهوية"
                            },
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = if (backCaptured) GreenDark else InkMuted
                        )
                    }
                    OutlinedButton(
                        onClick = { if (hasCameraPermission) onCaptureBack() else onRequestCameraPermission() },
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("capture_back_id_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (backCaptured) "إعادة" else "تصوير",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBackStep,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderLine)
                ) {
                    Text("رجوع", fontFamily = TajawalFontFamily, color = InkMuted)
                }

                Button(
                    onClick = onProceedToSelfie,
                    enabled = frontCaptured && frontFaceOk && backCaptured && !isProcessing,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GreenPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("proceed_to_selfie_button")
                ) {
                    Text(
                        text = "التالي: التقاط سيلفي",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveSelfieLivenessStep(
    hasCameraPermission: Boolean,
    liveFaceDetected: Boolean,
    livenessPassed: Boolean,
    isSaving: Boolean,
    onRequestCameraPermission: () -> Unit,
    onFaceStateChanged: (faceDetected: Boolean, livenessPassed: Boolean) -> Unit,
    onCompleteVerification: () -> Unit,
    onBackStep: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Face,
                    contentDescription = null,
                    tint = GreenPrimary
                )
                Text(
                    text = "3. التقاط سيلفي محلي (فحص تموضع الوجه فقط)",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = InkPrimary
                )
            }

            Text(
                text = "انظر إلى الكاميرا الأمامية ثم ارمش أو حرّك رأسك داخل الإطار. ملاحظة: هذا فحص سطحي لتموضع الوجه فقط، لا يمنع الصور أو التزييف العميق ولا يجري مطابقة بيومترية 1:1.",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkDetails,
                lineHeight = 19.sp
            )

            if (!hasCameraPermission) {
                OutlinedButton(
                    onClick = onRequestCameraPermission,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "السماح بالكاميرا للسيلفي",
                        fontFamily = TajawalFontFamily,
                        color = GreenPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                val cameraController = remember {
                    LifecycleCameraController(context).apply {
                        cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                }
                val faceDetector = remember {
                    val options = FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                        .build()
                    FaceDetection.getClient(options)
                }

                DisposableEffect(lifecycleOwner) {
                    val mainExecutor = ContextCompat.getMainExecutor(context)
                    cameraController.setImageAnalysisAnalyzer(
                        mainExecutor,
                        MlKitAnalyzer(
                            listOf(faceDetector),
                            CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                            mainExecutor
                        ) { result ->
                            val faces = result.getValue(faceDetector)
                            val primaryFace = faces?.firstOrNull()
                            if (primaryFace == null) {
                                onFaceStateChanged(false, false)
                            } else {
                                val blinked = (primaryFace.leftEyeOpenProbability ?: 1f) < 0.38f ||
                                    (primaryFace.rightEyeOpenProbability ?: 1f) < 0.38f
                                val headTurned = abs(primaryFace.headEulerAngleY) > 13f
                                onFaceStateChanged(true, blinked || headTurned)
                            }
                        }
                    )
                    cameraController.bindToLifecycle(lifecycleOwner)
                    onDispose {
                        cameraController.clearImageAnalysisAnalyzer()
                        faceDetector.close()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                controller = cameraController
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (livenessPassed) GreenTintBadge else NoticeAmberBg,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (livenessPassed) Icons.Rounded.CheckCircle else Icons.Outlined.Security,
                                contentDescription = null,
                                tint = if (livenessPassed) GreenDark else NoticeAmberText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    livenessPassed -> "تم رصد حركة/ومضة وجه أمام الكاميرا (فحص تموضع فقط)"
                                    liveFaceDetected -> "الوجه داخل الإطار — ارمش أو حرّك رأسك قليلاً"
                                    else -> "ضع وجهك داخل الإطار"
                                },
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (livenessPassed) GreenDark else NoticeAmberText
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBackStep,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderLine)
                ) {
                    Text("رجوع", fontFamily = TajawalFontFamily, color = InkMuted)
                }

                Button(
                    onClick = onCompleteVerification,
                    enabled = livenessPassed && !isSaving,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GreenPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("complete_liveness_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "اعتماد التوثيق وحذف الصور",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
