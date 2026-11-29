package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.ContractRepository
import com.example.data.UserProfile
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
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.util.CryptoAndPdfUtils
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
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
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentityVerificationScreen(
    currentUserId: String,
    userProfile: UserProfile?,
    repository: ContractRepository,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var consentAccepted by remember { mutableStateOf(false) }
    var currentStep by remember { mutableIntStateOf(0) } // 0=Consent, 1=ID Photos, 2=Live Selfie Liveness
    var frontIdFile by remember { mutableStateOf<File?>(null) }
    var backIdFile by remember { mutableStateOf<File?>(null) }
    var frontIdFaceOk by remember { mutableStateOf(false) }
    var frontIdTextChars by remember { mutableIntStateOf(0) }
    var backIdTextChars by remember { mutableIntStateOf(0) }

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
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }

    val captureIdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedFile = pendingCaptureFile
        if (!success || capturedFile == null || !capturedFile.exists()) {
            return@rememberLauncherForActivityResult
        }
        isProcessing = true
        statusMessage = null
        scope.launch {
            val analysisResult = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = BitmapFactory.decodeFile(capturedFile.absolutePath)
                        ?: throw IllegalStateException("تعذر قراءة الصورة.")
                    val inputImage = InputImage.fromBitmap(bmp, 0)
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    val textResult = recognizer.process(inputImage).await()
                    val charCount = textResult.text.replace(Regex("\\s+"), "").length

                    val faceOk = if (pendingCaptureTarget == "front") {
                        val faceOpts = FaceDetectorOptions.Builder()
                            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                            .build()
                        val detector = FaceDetection.getClient(faceOpts)
                        val faces = detector.process(inputImage).await()
                        faces.isNotEmpty()
                    } else {
                        true
                    }
                    charCount to faceOk
                }
            }
            isProcessing = false
            if (analysisResult.isSuccess) {
                val (chars, faceOk) = analysisResult.getOrThrow()
                if (pendingCaptureTarget == "front") {
                    frontIdFile?.delete()
                    frontIdFile = capturedFile
                    frontIdTextChars = chars
                    frontIdFaceOk = faceOk
                    if (!faceOk) {
                        statusMessage = "لم نتمكن من رؤية الوجه بوضوح على البطاقة. يمكنك إعادة التصوير بإضاءة أفضل."
                    }
                } else {
                    backIdFile?.delete()
                    backIdFile = capturedFile
                    backIdTextChars = chars
                }
            } else {
                statusMessage = analysisResult.exceptionOrNull()?.localizedMessage ?: "تعذر فحص صورة البطاقة."
            }
        }
    }

    val startIdCapture: (String) -> Unit = { target ->
        val dir = File(context.cacheDir, "id_verify").apply { mkdirs() }
        val file = File(dir, "id_${target}_${System.currentTimeMillis()}.jpg")
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCaptureTarget = target
        pendingCaptureFile = file
        captureIdLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            statusMessage = "يلزم السماح بالكاميرا لإجراء التحقق من الهوية والسيلفي الحيّ."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            frontIdFile?.delete()
            backIdFile?.delete()
        }
    }

    Scaffold(
        containerColor = PaperBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PaperBackground,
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
                        text = "توثيق الهاتف والهوية",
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
                PhoneSmsVerificationCard(
                    userProfile = userProfile,
                    repository = repository
                )

                if (userProfile?.isIdVerified == true) {
                    VerifiedStatusCard(
                        proofHash = userProfile.verificationIdHash.orEmpty(),
                        isBusy = isProcessing,
                        onClearProof = {
                            isProcessing = true
                            scope.launch {
                                val res = repository.clearVerificationProof()
                                isProcessing = false
                                statusMessage = if (res.isSuccess) {
                                    "تم حذف نتيجة التوثيق من ملفك الشخصي."
                                } else {
                                    "تعذر حذف بيانات التوثيق."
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
                        frontCaptured = frontIdFile != null,
                        frontFaceOk = frontIdFaceOk,
                        frontChars = frontIdTextChars,
                        backCaptured = backIdFile != null,
                        backChars = backIdTextChars,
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
                                val proofInput = listOf(
                                    currentUserId,
                                    "frontChars=$frontIdTextChars",
                                    "frontFace=$frontIdFaceOk",
                                    "backChars=$backIdTextChars",
                                    "liveness=$livenessPassed",
                                    "ts=${System.currentTimeMillis()}"
                                ).joinToString("|")
                                val proofHash = CryptoAndPdfUtils.sha256Hex(proofInput)

                                // Purge sensitive ID image files from cache immediately
                                frontIdFile?.delete()
                                backIdFile?.delete()
                                frontIdFile = null
                                backIdFile = null

                                val res = repository.saveVerificationProof(proofHash)
                                isProcessing = false
                                if (res.isSuccess) {
                                    currentStep = 0
                                    statusMessage = "تم توثيق هويتك بالسيلفي الحيّ وحذف صور البطاقة فورًا."
                                } else {
                                    statusMessage = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ نتيجة التوثيق."
                                }
                            }
                        },
                        onBackStep = { currentStep = 1 }
                    )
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
                        text = "تنبيه قانوني وخصوصية: يتم فحص الهوية والسيلفي الحيّ محليًا على جهازك ولا تُرفع صور البطاقة أو تُحفظ على أي خادم عام. هذا التوثيق يرفع الموثوقية داخل أرشيف «اتفقنا»، لكنه لا يُغني عن مزودي KYC المعتمدين (مثل Sumsub أو Onfido أو Veriff) ولا عن التوثيق القانوني الرسمي.",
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

@Composable
private fun PhoneSmsVerificationCard(
    userProfile: UserProfile?,
    repository: ContractRepository
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    val existingVerifiedPhone = userProfile?.phoneNumber?.takeIf { userProfile.phoneVerified && it.isNotBlank() }
        ?: Firebase.auth.currentUser?.phoneNumber?.takeIf { it.isNotBlank() }

    var phoneInput by remember(existingVerifiedPhone) {
        mutableStateOf(existingVerifiedPhone.orEmpty())
    }
    var otpCodeInput by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var isSendingSms by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var smsStatusMessage by remember { mutableStateOf<String?>(null) }
    var smsErrorMessage by remember { mutableStateOf<String?>(null) }

    fun completePhoneLinking(credential: PhoneAuthCredential, submittedPhone: String) {
        scope.launch {
            isVerifyingOtp = true
            smsErrorMessage = null
            val currentUser = Firebase.auth.currentUser
            if (currentUser == null) {
                isVerifyingOtp = false
                smsErrorMessage = "يجب تسجيل الدخول بحساب Google أولاً."
                return@launch
            }
            val linkResult = try {
                currentUser.linkWithCredential(credential).await()
                Result.success(Unit)
            } catch (e: FirebaseAuthUserCollisionException) {
                Result.failure(IllegalStateException("رقم الهاتف هذا مرتبط بحساب Google آخر بالفعل."))
            } catch (e: FirebaseAuthException) {
                val alreadyHasPhone = e.errorCode == "ERROR_PROVIDER_ALREADY_LINKED" ||
                    currentUser.providerData.any { it.providerId == PhoneAuthProvider.PROVIDER_ID }
                if (alreadyHasPhone) {
                    runCatching { currentUser.updatePhoneNumber(credential).await() }
                } else {
                    Result.failure(e)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }

            if (linkResult.isFailure) {
                isVerifyingOtp = false
                smsErrorMessage = linkResult.exceptionOrNull()?.localizedMessage ?: "تعذر ربط رقم الهاتف بالحساب."
                return@launch
            }

            val finalPhone = Firebase.auth.currentUser?.phoneNumber?.takeIf { it.isNotBlank() } ?: submittedPhone
            val saveRes = repository.saveVerifiedPhoneNumber(finalPhone)
            isVerifyingOtp = false
            isSendingSms = false
            if (saveRes.isSuccess) {
                verificationId = null
                otpCodeInput = ""
                smsStatusMessage = "تم توثيق رقم الهاتف $finalPhone برسالة SMS وربطه بحساب Google الخاص بك."
            } else {
                smsErrorMessage = saveRes.exceptionOrNull()?.localizedMessage ?: "تم الربط لكن تعذر تحديث الملف الشخصي."
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardWhite,
        border = BorderStroke(
            1.dp,
            if (existingVerifiedPhone != null) GreenPrimary.copy(alpha = 0.35f) else CardBorder
        ),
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
                    imageVector = if (existingVerifiedPhone != null) Icons.Rounded.PhoneAndroid else Icons.Rounded.Sms,
                    contentDescription = null,
                    tint = GreenPrimary
                )
                Column {
                    Text(
                        text = "إثبات رقم الهاتف برسالة SMS",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = InkPrimary
                    )
                    Text(
                        text = "يربط رقم تليفونك الحقيقي بحساب Google لإثبات هويتك وإرادتك عند التوقيع",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkMuted
                    )
                }
            }

            if (existingVerifiedPhone != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GreenTintBadge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = GreenDark,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "الهاتف موثّق حاليًا: $existingVerifiedPhone",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = GreenDark
                        )
                    }
                }
            }

            OutlinedTextField(
                value = phoneInput,
                onValueChange = {
                    phoneInput = it.filter { ch -> ch.isDigit() || ch == '+' }.take(20)
                    smsErrorMessage = null
                },
                label = {
                    Text(
                        text = "رقم الهاتف بالصيغة الدولية",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp
                    )
                },
                placeholder = {
                    Text(
                        text = "+201012345678",
                        fontFamily = DmSansFontFamily,
                        fontSize = 13.sp,
                        color = InkPlaceholder
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(11.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FieldBg,
                    unfocusedContainerColor = FieldBg,
                    focusedBorderColor = GreenPrimary,
                    unfocusedBorderColor = BorderLine
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_phone_input")
            )

            Button(
                onClick = {
                    val cleanPhone = phoneInput.trim()
                    if (!cleanPhone.startsWith("+") || cleanPhone.length < 9) {
                        smsErrorMessage = "أدخل رقم الهاتف بالصيغة الدولية مسبوقًا بعلامة + مثل +201012345678"
                        return@Button
                    }
                    if (activity == null) {
                        smsErrorMessage = "تعذر الوصول للنشاط الحالي لإجراء التحقق."
                        return@Button
                    }
                    isSendingSms = true
                    smsErrorMessage = null
                    smsStatusMessage = null

                    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                            completePhoneLinking(credential, cleanPhone)
                        }

                        override fun onVerificationFailed(e: FirebaseException) {
                            isSendingSms = false
                            val isDisabled = (e is FirebaseAuthException && e.errorCode == "ERROR_OPERATION_NOT_ALLOWED") ||
                                (e.localizedMessage?.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) == true)
                            smsErrorMessage = when {
                                isDisabled -> "ميزة التحقق عبر SMS غير مفعّلة بعد في مشروع Firebase. يرجى تفعيل Phone Sign-in من Firebase Console > Authentication > Sign-in method."
                                e is FirebaseTooManyRequestsException -> "تم تجاوز الحد المسموح مؤقتًا لرسائل SMS. حاول لاحقًا."
                                else -> e.localizedMessage ?: "تعذر إرسال رسالة SMS للتحقق."
                            }
                        }

                        override fun onCodeSent(
                            verId: String,
                            token: PhoneAuthProvider.ForceResendingToken
                        ) {
                            isSendingSms = false
                            verificationId = verId
                            resendToken = token
                            smsStatusMessage = "تم إرسال رمز التحقق برسالة SMS إلى $cleanPhone."
                        }
                    }

                    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
                        .setPhoneNumber(cleanPhone)
                        .setTimeout(60L, TimeUnit.SECONDS)
                        .setActivity(activity)
                        .setCallbacks(callbacks)
                    resendToken?.let { builder.setForceResendingToken(it) }
                    PhoneAuthProvider.verifyPhoneNumber(builder.build())
                },
                enabled = !isSendingSms && !isVerifyingOtp,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenPrimary,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("send_sms_otp_button")
            ) {
                if (isSendingSms) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (verificationId == null) {
                        if (existingVerifiedPhone == null) "إرسال رمز التحقق عبر SMS" else "تحديث / إعادة توثيق الرقم"
                    } else {
                        "إعادة إرسال رمز SMS"
                    },
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            val activeVerificationId = verificationId
            if (activeVerificationId != null) {
                OutlinedTextField(
                    value = otpCodeInput,
                    onValueChange = {
                        otpCodeInput = it.filter { ch -> ch.isDigit() }.take(8)
                        smsErrorMessage = null
                    },
                    label = {
                        Text(
                            text = "رمز التحقق المكون من 6 أرقام",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "123456",
                            fontFamily = DmSansFontFamily,
                            fontSize = 13.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(11.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = GreenPrimary,
                        unfocusedBorderColor = BorderLine
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_otp_input")
                )

                Button(
                    onClick = {
                        val code = otpCodeInput.trim()
                        if (code.length < 4) {
                            smsErrorMessage = "أدخل رمز التحقق المرسل في رسالة SMS."
                            return@Button
                        }
                        val credential = PhoneAuthProvider.getCredential(activeVerificationId, code)
                        completePhoneLinking(credential, phoneInput.trim())
                    },
                    enabled = !isVerifyingOtp && otpCodeInput.trim().length >= 4,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GreenDark,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("verify_sms_otp_button")
                ) {
                    if (isVerifyingOtp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = "تأكيد الرمز وربط الهاتف بالحساب",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            smsStatusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GreenTintBadge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = GreenDark,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            smsErrorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NoticeAmberBg,
                    border = BorderStroke(1.dp, NoticeAmberBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = OverdueColor,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun VerifiedStatusCard(
    proofHash: String,
    isBusy: Boolean,
    onClearProof: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = GreenTintBadge,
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
                    text = "حسابك موثّق بالهوية والسيلفي الحيّ",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = GreenDark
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
                    text = "حذف بيانات التوثيق",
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
                text = "• تصوير الوجه الأمامي والخلفي للهوية وفحصهما تلقائيًا على جهازك.\n• التقاط سيلفي حيّ مع اختبار وميض العين أو حركة الرأس لمنع الانتحال.\n• حذف صور الهوية فورًا من الذاكرة المؤقتة، وحفظ نتيجة التحقق وبصمة SHA-256 فقط.",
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
    frontCaptured: Boolean,
    frontFaceOk: Boolean,
    frontChars: Int,
    backCaptured: Boolean,
    backChars: Int,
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
                    text = "2. تصوير الوجه الأمامي والخلفي للهوية",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = InkPrimary
                )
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
                        text = "جارٍ فحص الهوية عبر OCR واكتشاف الوجه على جهازك...",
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
                        text = "التالي: السيلفي الحيّ",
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
                    text = "3. السيلفي الحيّ ومكافحة الانتحال",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = InkPrimary
                )
            }

            Text(
                text = "انظر إلى الكاميرا الأمامية ثم ارمش بعينيك أو حرّك رأسك قليلاً لليمين أو اليسار لتأكيد وجودك الحقيقي.",
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkDetails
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
                                    livenessPassed -> "تم التحقق من الحيوية بنجاح!"
                                    liveFaceDetected -> "وجهك ظاهر — ارمش أو حرّك رأسك قليلاً"
                                    else -> "ضع وجهك داخل الإطار"
                                },
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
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
