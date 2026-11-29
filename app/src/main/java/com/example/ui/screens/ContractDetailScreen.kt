package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractRecord
import com.example.data.ContractSignature
import com.example.data.ContractStatus
import com.example.ui.ContractDetailUiState
import com.example.ui.ContractDetailViewModel
import com.example.ui.components.SignaturePadDialog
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
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OrangePillBg
import com.example.ui.theme.OrangePillFg
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.ToastDarkBg
import com.example.util.AgreementFormatters
import com.example.util.CryptoAndPdfUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ContractDetailScreen(
    currentUserId: String,
    uiState: ContractDetailUiState,
    viewModel: ContractDetailViewModel,
    onOpenIdentityVerification: () -> Unit,
    onOpenSharedSpace: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var previewImageAttachment by remember { mutableStateOf<ContractAttachment?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUri
        if (success && capturedUri != null) {
            viewModel.attachImage(context, capturedUri, "captured_doc_${System.currentTimeMillis()}.jpg")
        }
    }

    val launchCameraCapture: () -> Unit = {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(dir, "doc_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImage(context, uri, "gallery_doc_${System.currentTimeMillis()}.jpg")
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachPdfDocument(context, uri)
        }
    }

    Scaffold(
        containerColor = PaperBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    containerColor = ToastDarkBg,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = data.visuals.message,
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp
                    )
                }
            }
        },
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
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = InkPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = uiState.contract?.title ?: "تفاصيل العقد",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1
                    )
                },
                actions = {
                    uiState.contract?.let { contract ->
                        OutlinedButton(
                            onClick = {
                                viewModel.exportVerifiablePdf(context) { pdfFile ->
                                    val pdfUri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        pdfFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, pdfUri)
                                        putExtra(Intent.EXTRA_SUBJECT, contract.title)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "تصدير / مشاركة نسخة PDF موثقة")
                                    )
                                }
                            },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("export_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = "تصدير PDF",
                                tint = GreenPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "PDF",
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = GreenPrimary
                            )
                        }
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
            when {
                uiState.isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GreenPrimary)
                    }
                }
                !uiState.errorMessage.isNullOrBlank() -> {
                    Text(
                        text = uiState.errorMessage,
                        fontFamily = TajawalFontFamily,
                        color = OverdueColor,
                        modifier = Modifier.padding(24.dp)
                    )
                }
                uiState.contract == null -> {
                    Text(
                        text = "لم يتم العثور على هذا العقد أو ليست لديك صلاحية عرضه.",
                        fontFamily = TajawalFontFamily,
                        color = InkMuted,
                        modifier = Modifier.padding(24.dp)
                    )
                }
                else -> {
                    val contract = uiState.contract
                    val alreadySigned = uiState.signatures.any { it.userId == currentUserId }
                    val isPhoneVerified = uiState.userProfile?.phoneVerified == true ||
                        !Firebase.auth.currentUser?.phoneNumber.isNullOrBlank()

                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 860.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (uiState.isBusy) {
                            item {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = GreenPrimary
                                )
                            }
                        }

                        // 1. Lock / Status Banner
                        item {
                            StatusAndLockBanner(contract = contract)
                        }

                        // 1b. Bilateral Shared Space link
                        contract.spaceId?.takeIf { it.isNotBlank() }?.let { spaceId ->
                            item {
                                SharedSpaceLinkBanner(
                                    onClick = { onOpenSharedSpace(spaceId) }
                                )
                            }
                        }

                        // 2. Contract Terms & Cryptographic Hash Card
                        item {
                            ContractOverviewCard(
                                contract = contract,
                                onCopyHash = {
                                    copyToClipboard(context, "Contract SHA-256", contract.snapshotHash)
                                }
                            )
                        }

                        // 3. Parties & Secret Invite Card
                        item {
                            PartiesAndInviteCard(
                                contract = contract,
                                onCopyCode = {
                                    copyToClipboard(context, "Invite Code", contract.inviteCode)
                                },
                                onShareInvite = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, AgreementFormatters.buildInviteShareText(contract))
                                    }
                                    context.startActivity(Intent.createChooser(intent, "مشاركة دعوة العقد"))
                                }
                            )
                        }

                        // 4. Digital Signatures Section
                        item {
                            SignaturesSectionCard(
                                contract = contract,
                                signatures = uiState.signatures,
                                alreadySigned = alreadySigned,
                                isIdVerified = uiState.userProfile?.isIdVerified == true,
                                isPhoneVerified = isPhoneVerified,
                                isBusy = uiState.isBusy,
                                onOpenSignaturePad = { showSignatureDialog = true },
                                onOpenIdentityVerification = onOpenIdentityVerification
                            )
                        }

                        // 5. Captured Documents & Attachments Section
                        item {
                            AttachmentsSectionCard(
                                currentUserId = currentUserId,
                                contract = contract,
                                attachments = uiState.attachments,
                                isBusy = uiState.isBusy,
                                onCaptureCamera = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        launchCameraCapture()
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                onPickImage = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onPickPdf = {
                                    pdfPickerLauncher.launch(arrayOf("application/pdf"))
                                },
                                onPreviewAttachment = { previewImageAttachment = it },
                                onDeleteAttachment = { viewModel.deleteAttachment(it) }
                            )
                        }

                        // 6. Append-only Audit Trail
                        item {
                            AuditTrailCard(logs = uiState.auditLogs)
                        }

                        // 7. Complete Contract CTA
                        if (contract.statusEnum == ContractStatus.SIGNED) {
                            item {
                                Button(
                                    onClick = viewModel::markCompleted,
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GreenPrimary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("mark_completed_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "تأكيد إتمام تنفيذ العقد وإغلاقه نهائيًا",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }

                        item { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    val contract = uiState.contract
    if (showSignatureDialog && contract != null) {
        SignaturePadDialog(
            contractTitle = contract.title,
            snapshotHash = contract.snapshotHash,
            isIdVerified = uiState.userProfile?.isIdVerified == true,
            onConfirmSign = { svgPath ->
                showSignatureDialog = false
                viewModel.signContract(svgPath)
            },
            onDismiss = { showSignatureDialog = false }
        )
    }

    previewImageAttachment?.let { att ->
        val bmp = remember(att.previewBase64) {
            att.previewBase64?.let { b64 ->
                runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
        }
        if (bmp != null) {
            Dialog(onDismissRequest = { previewImageAttachment = null }) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardWhite
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = att.fileName,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = InkPrimary
                        )
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = att.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Text(
                            text = "SHA-256: ${att.sha256Hash}",
                            fontFamily = DmSansFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusAndLockBanner(contract: ContractRecord) {
    val status = contract.statusEnum
    val isLocked = status.isLockedForEdits
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isLocked) GreenTintBadge else NoticeAmberBg,
        border = BorderStroke(1.dp, if (isLocked) GreenPrimary.copy(alpha = 0.25f) else NoticeAmberBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Rounded.Key,
                contentDescription = null,
                tint = if (isLocked) GreenDark else NoticeAmberText,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "الحالة: ${status.displayLabel}",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (isLocked) GreenDark else NoticeAmberText
                )
                Text(
                    text = if (isLocked) {
                        "هذا العقد مقفل ضد التعديل أو الحذف حفاظًا على سلامة التوقيعات والمرفقات."
                    } else if (contract.signatureCount > 0L) {
                        "بدأ التوقيع على هذا العقد — تم قفل البنود وبانتظار توقيع الطرف الآخر."
                    } else {
                        "يمكنك مشاركة كود الدعوة مع الطرف الآخر للمراجعة والتوقيع وإضافة المستندات."
                    },
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = if (isLocked) GreenDark else NoticeAmberText
                )
            }
        }
    }
}

@Composable
private fun SharedSpaceLinkBanner(
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("open_shared_space_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GreenTintBadge),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = GreenPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "المساحة المشتركة بين الطرفين",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = InkPrimary
                    )
                    Text(
                        text = "اضغط لعرض كل العقود السابقة والمستقبلية بينكما",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = GreenDark
                    )
                }
            }
            Text(
                text = "فتح ↗",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = GreenPrimary
            )
        }
    }
}

@Composable
private fun ContractOverviewCard(
    contract: ContractRecord,
    onCopyHash: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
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
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = contract.typeEnum.containerColor
                ) {
                    Text(
                        text = contract.typeEnum.displayLabel,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = contract.typeEnum.contentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                contract.amount?.let { amt ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = OrangePillBg
                    ) {
                        Text(
                            text = "${AgreementFormatters.formatAmount(amt)} ${contract.currency}",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = OrangePillFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            contract.dueDate?.takeIf { it.isNotBlank() }?.let { due ->
                val (label, _) = AgreementFormatters.formatDueBadge(
                    due,
                    contract.statusEnum == ContractStatus.COMPLETED
                )
                Text(
                    text = "موعد الاستحقاق: $label ($due)",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )
            }

            HorizontalDivider(color = BorderLine)

            Text(
                text = "البنود والشروط",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = InkPrimary
            )
            Text(
                text = contract.terms.ifBlank { "لا توجد بنود إضافية مكتوبة." },
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkDetails,
                lineHeight = 20.sp
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SoftSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCopyHash)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "البصمة الرقمية لمحتوى العقد (SHA-256)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = contract.snapshotHash,
                            fontFamily = DmSansFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted,
                            maxLines = 1
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "نسخ البصمة",
                        tint = GreenPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PartiesAndInviteCard(
    contract: ContractRecord,
    onCopyCode: () -> Unit,
    onShareInvite: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "الأطراف والدعوة السرية",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = InkPrimary
            )
            Text(
                text = "منشئ العقد: ${contract.creatorName} (${contract.creatorEmail})",
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkDetails
            )
            if (contract.invitedPartyName.isNotBlank() || contract.invitedPartyContact.isNotBlank()) {
                Text(
                    text = "الطرف المدعو: ${contract.invitedPartyName.ifBlank { "غير محدد" }} ${
                        contract.invitedPartyContact.takeIf { it.isNotBlank() }?.let { "· $it" }.orEmpty()
                    }",
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkDetails
                )
            }
            if (contract.requirePhoneVerification) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = GreenTintBadge
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sms,
                            contentDescription = null,
                            tint = GreenDark,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "يشترط للتوقيع الدخول بحساب Google + تأكيد رقم الهاتف برسالة SMS",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = GreenDark
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GreenTintBadge,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onCopyCode)
                        .testTag("copy_invite_code_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "كود الدعوة السري",
                                fontFamily = TajawalFontFamily,
                                fontSize = 10.sp,
                                color = GreenDark
                            )
                            Text(
                                text = contract.inviteCode,
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = GreenDark
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "نسخ كود الدعوة",
                            tint = GreenDark,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Button(
                    onClick = onShareInvite,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GreenPrimary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("share_invite_detail_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "إرسال دعوة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SignaturesSectionCard(
    contract: ContractRecord,
    signatures: List<ContractSignature>,
    alreadySigned: Boolean,
    isIdVerified: Boolean,
    isPhoneVerified: Boolean,
    isBusy: Boolean,
    onOpenSignaturePad: () -> Unit,
    onOpenIdentityVerification: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val requiresSmsGate = contract.requirePhoneVerification && !isPhoneVerified

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "التوقيعات الرقمية (${signatures.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = InkPrimary
                )
                if (!isIdVerified || !isPhoneVerified) {
                    Text(
                        text = if (!isPhoneVerified) "وثّق الهاتف والهوية ↑" else "وثّق هويتك قبل التوقيع ↑",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = OrangePillFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenIdentityVerification)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }

            if (signatures.isEmpty()) {
                Text(
                    text = "لم يتم توقيع هذا العقد بعد.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkMuted
                )
            } else {
                signatures.forEach { sig ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FieldBg,
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sig.signerName,
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "${if (sig.role == "CREATOR") "منشئ العقد" else "الطرف الآخر"} · ${sig.signerEmail}",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp,
                                        color = InkMuted
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (sig.phoneVerified && !sig.verifiedPhone.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = GreenTintBadge
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PhoneAndroid,
                                                    contentDescription = null,
                                                    tint = GreenDark,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "SMS: ${sig.verifiedPhone}",
                                                    fontFamily = DmSansFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = GreenDark
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sig.verificationStatus == "verified_id_selfie") {
                                            GreenTintBadge
                                        } else {
                                            SoftSurface
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (sig.verificationStatus == "verified_id_selfie") {
                                                    Icons.Rounded.Verified
                                                } else {
                                                    Icons.Outlined.VerifiedUser
                                                },
                                                contentDescription = null,
                                                tint = if (sig.verificationStatus == "verified_id_selfie") {
                                                    GreenDark
                                                } else {
                                                    InkMuted
                                                },
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (sig.verificationStatus == "verified_id_selfie") {
                                                    "هوية وسيلفي"
                                                } else {
                                                    "حساب Google"
                                                },
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                color = if (sig.verificationStatus == "verified_id_selfie") {
                                                    GreenDark
                                                } else {
                                                    InkMuted
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardWhite)
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                    val path = CryptoAndPdfUtils.parseSvgPathToAndroidPath(
                                        sig.signatureSvgPath,
                                        RectF(0f, 0f, size.width, size.height)
                                    ).asComposePath()
                                    drawPath(
                                        path = path,
                                        color = InkPrimary,
                                        style = Stroke(
                                            width = 2.5.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }

                            val signedTime = sig.signedAt?.toDate()?.let { fmt.format(it) } ?: "الآن"
                            Text(
                                text = "الجهاز: ${sig.deviceModel} · الوقت: $signedTime",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )
                        }
                    }
                }
            }

            if (!alreadySigned && contract.statusEnum != ContractStatus.COMPLETED) {
                if (requiresSmsGate) {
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
                                text = "يتطلب هذا العقد إثبات هويتك برسالة SMS على هاتفك مع حساب Google قبل التوقيع.",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = NoticeAmberText
                            )
                            OutlinedButton(
                                onClick = onOpenIdentityVerification,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NoticeAmberText.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("verify_phone_before_sign_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sms,
                                    contentDescription = null,
                                    tint = NoticeAmberText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "توثيق رقم الهاتف برسالة SMS أولاً",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = NoticeAmberText
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onOpenSignaturePad,
                    enabled = !isBusy && !requiresSmsGate,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GreenPrimary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_signature_pad_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Draw,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (requiresSmsGate) {
                            "أكمل توثيق SMS لفتح التوقيع"
                        } else {
                            "وقّع الآن بالبصمة الرقمية"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentsSectionCard(
    currentUserId: String,
    contract: ContractRecord,
    attachments: List<ContractAttachment>,
    isBusy: Boolean,
    onCaptureCamera: () -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onPreviewAttachment: (ContractAttachment) -> Unit,
    onDeleteAttachment: (ContractAttachment) -> Unit
) {
    val unlocked = !contract.statusEnum.isLockedForEdits

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "المستندات والمرفقات المصورة (${attachments.size})",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = InkPrimary
            )

            if (unlocked) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCaptureCamera,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("capture_doc_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CameraAlt,
                            contentDescription = null,
                            tint = GreenPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "تصوير مستند",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = GreenPrimary
                        )
                    }

                    OutlinedButton(
                        onClick = onPickImage,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pick_doc_image_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            tint = InkPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "صورة من المعرض",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                    }

                    OutlinedButton(
                        onClick = onPickPdf,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pick_doc_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PictureAsPdf,
                            contentDescription = null,
                            tint = InkPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "ملف PDF",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                    }
                }
            }

            if (attachments.isEmpty()) {
                Text(
                    text = "لا توجد مستندات مرفقة بعد. يمكنك تصوير الكمبيالة أو الفواتير وإرفاقها هنا.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted
                )
            } else {
                attachments.forEach { att ->
                    val thumb = remember(att.previewBase64) {
                        att.previewBase64?.let { b64 ->
                            runCatching {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }.getOrNull()
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FieldBg,
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = thumb != null) { onPreviewAttachment(att) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = att.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(OrangePillBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PictureAsPdf,
                                        contentDescription = att.fileName,
                                        tint = OrangePillFg
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = att.fileName,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = InkPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "بواسطة ${att.uploadedByName} · ${(att.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted
                                )
                                Text(
                                    text = "SHA-256: ${att.sha256Hash.take(20)}...",
                                    fontFamily = DmSansFontFamily,
                                    fontSize = 10.sp,
                                    color = InkSubtle
                                )
                            }

                            if (unlocked && att.uploadedByUid == currentUserId) {
                                IconButton(
                                    onClick = { onDeleteAttachment(att) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "حذف المرفق",
                                        tint = OverdueColor,
                                        modifier = Modifier.size(18.dp)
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
private fun AuditTrailCard(logs: List<ContractAuditLog>) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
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
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = GreenPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "سجل التدقيق الزمني (${logs.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = InkPrimary
                )
            }

            if (logs.isEmpty()) {
                Text(
                    text = "لا توجد أحداث مسجلة بعد.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted
                )
            } else {
                logs.forEach { log ->
                    val timeText = log.createdAt?.toDate()?.let { fmt.format(it) } ?: "الآن"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SoftSurface)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = log.summary,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = "${log.actorName} · $timeText · ${log.deviceInfo}",
                            fontFamily = TajawalFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}
