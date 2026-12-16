package com.example.ui.screens

import com.example.ui.components.InteriorBar
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.egycloud.secureid.model.AuditTrustSource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.session.ServerStrongAuthGrant
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractSignature
import com.example.data.ContractStatus
import com.example.data.DocumentCategory
import com.example.notifications.ReminderHelper
import com.example.ui.ContractDetailUiState
import com.example.ui.ContractDetailViewModel
import com.example.ui.components.AiSummaryChecklistCard
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.components.ContractAuditSeparatedSection
import com.example.ui.components.DocumentCategoryAndTagsRow
import com.example.ui.components.DocumentCategoryFilterBar
import com.example.ui.components.DocumentScannerDialog
import com.example.ui.components.DocumentTagEditorDialog
import com.example.ui.components.ExpiryReminderDialog
import com.example.ui.components.ExtractedExpiryDatesBannerCard
import com.example.ui.components.InviteCounterpartyDialog
import com.example.ui.components.OfflineCacheBanner
import com.example.ui.components.SignaturePadDialog
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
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
import com.example.util.ExtractedExpiryDateCandidate
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

private data class DetailExpiryTarget(
    val documentId: String?,
    val documentName: String,
    val candidates: List<ExtractedExpiryDateCandidate>,
    val existingReminder: ContractExpiryReminder?
)

private data class PendingDetailExpirySave(
    val documentId: String?,
    val documentName: String,
    val expiryDateIso: String,
    val leadDays: Int,
    val sourceSnippet: String?
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ContractDetailScreen(
    currentUserId: String,
    uiState: ContractDetailUiState,
    viewModel: ContractDetailViewModel,
    isPrivateDocsProtected: Boolean = false,
    isPrivateDocsUnlocked: Boolean = true,
    isSharedSpacesProtected: Boolean = false,
    onVerifySensitiveAccess: (title: String, subtitle: String, onGranted: () -> Unit) -> Unit = { _, _, onGranted -> onGranted() },
    onRequestStrongAuth: (title: String, subtitle: String, allowRecoveryCode: Boolean, binding: com.egycloud.secureid.session.StrongAuthGrantBinding?, onGranted: (ServerStrongAuthGrant) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onCreateAgreementQr: ((QrChallengePurpose, ContractRecord) -> Unit)? = null,
    onVerifyAuthenticity: ((String) -> Unit)? = null,
    onOpenIdentityVerification: () -> Unit,
    onOpenSharedSpace: (String) -> Unit,
    onOpenContract: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showAmendmentDialog by remember { mutableStateOf(false) }
    var amendmentTitleInput by remember { mutableStateOf("") }
    var amendmentTermsInput by remember { mutableStateOf("") }
    var showEditContractTagsDialog by remember { mutableStateOf(false) }
    var editingAttachmentTags by remember { mutableStateOf<ContractAttachment?>(null) }
    var previewImageAttachment by remember { mutableStateOf<ContractAttachment?>(null) }
    var showDocumentScanner by remember { mutableStateOf(false) }
    var scannerInitialUri by remember { mutableStateOf<Uri?>(null) }
    var readyFormalPdf by remember { mutableStateOf<File?>(null) }
    var readyScannedPdf by remember { mutableStateOf<File?>(null) }
    var expiryReminderTarget by remember { mutableStateOf<DetailExpiryTarget?>(null) }
    var pendingExpirySave by remember { mutableStateOf<PendingDetailExpirySave?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val pending = pendingExpirySave
        pendingExpirySave = null
        if (pending != null) {
            viewModel.saveExpiryReminder(
                context = context,
                documentId = pending.documentId,
                documentName = pending.documentName,
                expiryDateIso = pending.expiryDateIso,
                leadDays = pending.leadDays,
                sourceSnippet = pending.sourceSnippet
            )
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scannerInitialUri = uri
            showDocumentScanner = true
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachPdfDocument(context, uri)
        }
    }

    AnimatedThemeBackground {
        Scaffold(
            containerColor = Color.Transparent,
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
                InteriorBar(
                    title = uiState.contract?.title?.takeIf { it.isNotBlank() } ?: "تفاصيل العقد",
                    subtitle = "تفاصيل الاتفاق",
                    backTag = "detail_back_button",
                    onBack = onBack,
                    actions = {
                    uiState.contract?.let { contract ->
                        OutlinedButton(
                            onClick = {
                                onVerifySensitiveAccess(
                                    "تصدير نسخة عقد رسمية PDF",
                                    "تحقق بالبصمة أو الوجه لتجهيز وطباعة النسخة الرسمية من Firestore"
                                ) {
                                    viewModel.exportFormalPdfFromFirestore(context) { pdfFile ->
                                        readyFormalPdf = pdfFile
                                    }
                                }
                            },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("export_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = "إنشاء نسخة PDF رسمية للطباعة",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "PDF رسمي",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.White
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
                        CircularProgressIndicator(color = LocalAppPalette.current.primaryDark)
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
                    val alreadySigned = uiState.currentVersionSignatures.any { it.userId == currentUserId }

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
                                    color = LocalAppPalette.current.primaryDark
                                )
                            }
                        }

                        if (uiState.isOfflineMode) {
                            item {
                                OfflineCacheBanner(visible = true)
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
                                    isProtected = isSharedSpacesProtected,
                                    onClick = { onOpenSharedSpace(spaceId) }
                                )
                            }
                        }

                        // 2. Contract Terms & Cryptographic Hash Card
                        item {
                            ContractOverviewCard(
                                contract = contract,
                                isBusy = uiState.isBusy,
                                onEditTags = if (!contract.statusEnum.isLockedForEdits) {
                                    { showEditContractTagsDialog = true }
                                } else {
                                    null
                                },
                                onCopyHash = {
                                    copyToClipboard(context, "Contract SHA-256", contract.snapshotHash)
                                },
                                onSendPaymentReminder = viewModel::sendContractPaymentReminder
                            )
                        }

                        // 2a. Egy Cloud Secure ID Explicit Approval & Integrity Proof Card
                        item {
                            AgreementIntegrityAndApprovalCard(
                                contract = contract,
                                approvals = uiState.approvals,
                                isCurrentUserApprovalValid = uiState.isCurrentUserApprovalValid,
                                hasSupersededApproval = uiState.hasSupersededApprovalForCurrentUser,
                                isBusy = uiState.isBusy,
                                onRecordExplicitApproval = {
                                    onVerifySensitiveAccess(
                                        "اعتماد وموافقة صريحة على العقد",
                                        "تحقق بالبصمة أو الوجه لتسجيل موافقتك على النسخة v${contract.effectiveVersion}"
                                    ) {
                                        viewModel.recordExplicitApproval("BIOMETRIC_OR_DEVICE")
                                    }
                                },
                                onCreateAgreementQr = onCreateAgreementQr,
                                onVerifyAuthenticity = onVerifyAuthenticity
                            )
                        }

                        // 2b. AI Summary & Obligations Checklist Card
                        item {
                            AiSummaryChecklistCard(
                                title = "ملخص الذكاء الاصطناعي وقائمة الالتزامات",
                                subtitle = "تحليل تلقائي لبنود العقد والمرفقات الممسوحة عبر Gemini",
                                analyzeButtonLabel = "تحليل العقد واستخراج الالتزامات",
                                aiState = uiState.aiAnalysisState,
                                onAnalyze = { viewModel.analyzeContractWithAi() },
                                onToggleObligation = viewModel::toggleObligationCompleted,
                                testTagPrefix = "contract_detail"
                            )
                        }

                        // 2c. ML Kit OCR Expiry Date Reminder Banner
                        if (uiState.extractedExpiryCandidates.isNotEmpty() || uiState.expiryReminders.isNotEmpty()) {
                            item {
                                val primaryDocWithCandidates = uiState.attachments.firstOrNull {
                                    uiState.docExpiryCandidates[it.id]?.isNotEmpty() == true
                                }
                                val primaryReminder = uiState.expiryReminders.firstOrNull {
                                    it.documentId == primaryDocWithCandidates?.id
                                } ?: uiState.expiryReminders.firstOrNull()
                                ExtractedExpiryDatesBannerCard(
                                    documentName = primaryReminder?.documentName
                                        ?: primaryDocWithCandidates?.fileName
                                        ?: contract.title,
                                    candidates = uiState.extractedExpiryCandidates,
                                    activeReminder = primaryReminder,
                                    onOpenReminderDialog = {
                                        expiryReminderTarget = DetailExpiryTarget(
                                            documentId = primaryReminder?.documentId ?: primaryDocWithCandidates?.id,
                                            documentName = primaryReminder?.documentName
                                                ?: primaryDocWithCandidates?.fileName
                                                ?: contract.title,
                                            candidates = uiState.extractedExpiryCandidates,
                                            existingReminder = primaryReminder
                                        )
                                    }
                                )
                            }
                        }

                        // 3. Parties & Secret Invite Card
                        item {
                            PartiesAndInviteCard(
                                contract = contract,
                                isCreator = contract.creatorId == currentUserId,
                                onCopyCode = {
                                    copyToClipboard(context, "Invite Code", contract.inviteCode)
                                },
                                onOpenInviteFlow = { showInviteDialog = true },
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
                                signatures = uiState.currentVersionSignatures,
                                supersededSignatureCount = uiState.supersededSignatureCount,
                                alreadySigned = alreadySigned,
                                isIdVerified = uiState.userProfile?.isIdVerified == true,
                                isCurrentUserApprovalValid = uiState.isCurrentUserApprovalValid,
                                isBusy = uiState.isBusy,
                                onRequestExplicitApproval = {
                                    onRequestStrongAuth(
                                        "اعتماد الاتفاق وموافقة صريحة",
                                        "تحقق عبر مفتاح المرور Passkey أو رمز TOTP من الخادم لاعتماد النسخة v${contract.effectiveVersion}",
                                        false,
                                        com.egycloud.secureid.session.StrongAuthGrantBinding(
                                            action = "CONTRACT_APPROVE",
                                            targetId = contract.id,
                                            contractVersion = contract.effectiveVersion,
                                            snapshotHash = contract.snapshotHash
                                        )
                                    ) { grant ->
                                        viewModel.recordExplicitApproval(grant.authMethod, grant.grantId)
                                    }
                                },
                                onOpenSignaturePad = {
                                    onVerifySensitiveAccess(
                                        "فتح لوحة التوقيع الرقمي",
                                        "تحقق بالبصمة لفتح لوحة الرسم (يتطلب التوقيع النهائي مصادقة قوية من الخادم)"
                                    ) {
                                        showSignatureDialog = true
                                    }
                                },
                                onOpenIdentityVerification = onOpenIdentityVerification
                            )
                        }

                        // 5. Captured Documents & Attachments Section
                        item {
                            AttachmentsSectionCard(
                                currentUserId = currentUserId,
                                contract = contract,
                                attachments = uiState.attachments,
                                selectedCategory = uiState.selectedAttachmentCategory,
                                docExpiryCandidates = uiState.docExpiryCandidates,
                                expiryReminders = uiState.expiryReminders,
                                isPrivateDocsProtected = isPrivateDocsProtected,
                                isPrivateDocsUnlocked = isPrivateDocsUnlocked,
                                isBusy = uiState.isBusy,
                                onSelectCategory = viewModel::onAttachmentCategorySelected,
                                onEditAttachmentTags = { att -> editingAttachmentTags = att },
                                onCaptureCamera = {
                                    scannerInitialUri = null
                                    showDocumentScanner = true
                                },
                                onPickImage = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onPickPdf = {
                                    pdfPickerLauncher.launch(arrayOf("application/pdf"))
                                },
                                onUnlockAttachments = {
                                    onVerifySensitiveAccess(
                                        "فتح المستندات والمرفقات الخاصة",
                                        "تحقق بالبصمة أو الوجه لعرض المرفقات (${uiState.attachments.size})"
                                    ) { }
                                },
                                onPreviewAttachment = { att ->
                                    onVerifySensitiveAccess(
                                        "عرض مستند مرفق",
                                        "تحقق بالبصمة أو الوجه لفتح المستند الخاص"
                                    ) {
                                        previewImageAttachment = att
                                    }
                                },
                                onOpenAttachmentExpiryReminder = { att ->
                                    val cands = uiState.docExpiryCandidates[att.id].orEmpty()
                                    val rem = uiState.expiryReminders.firstOrNull { it.documentId == att.id }
                                    expiryReminderTarget = DetailExpiryTarget(
                                        documentId = att.id,
                                        documentName = att.fileName,
                                        candidates = cands,
                                        existingReminder = rem
                                    )
                                },
                                onExportScannedAsPdf = {
                                    onVerifySensitiveAccess(
                                        "تحويل المرفقات إلى PDF واحد",
                                        "تحقق بالبصمة أو الوجه لتصدير ومشاركة المرفقات كملف PDF موحّد"
                                    ) {
                                        viewModel.exportScannedAttachmentsAsPdf(context) { pdfFile ->
                                            readyScannedPdf = pdfFile
                                        }
                                    }
                                },
                                onDeleteAttachment = { viewModel.deleteAttachment(it) }
                            )
                        }

                        // 6. Append-only Audit Trail
                        item {
                            AuditTrailCard(logs = uiState.auditLogs)
                        }

                        // 7. Complete Contract / Signed Amendment CTAs
                        if (contract.statusEnum == ContractStatus.SIGNED) {
                            item {
                                Button(
                                    onClick = viewModel::markCompleted,
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LocalAppPalette.current.primaryDark,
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

                        if (contract.statusEnum.isLockedForEdits) {
                            item {
                                OutlinedButton(
                                    onClick = {
                                        amendmentTitleInput = "ملحق: ${contract.title}".take(100)
                                        amendmentTermsInput = contract.terms
                                        showAmendmentDialog = true
                                    },
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("create_amendment_button")
                                ) {
                                    Text(
                                        text = "إنشاء ملحق / إصدار جديد (مع حفظ هذا العقد وتوقيعاته)",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = LocalAppPalette.current.primaryDark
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
    }

    val contract = uiState.contract
    if (showAmendmentDialog && contract != null) {
        AlertDialog(
            onDismissRequest = { showAmendmentDialog = false },
            containerColor = CardWhite,
            title = {
                Text(
                    text = "إنشاء ملحق جديد لعقد موقع",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "سيبقى العقد الأصلي وتوقيعاته التاريخية محفوظة دون أي تعديل، وسيبدأ الملحق كتعاقد جديد يتطلب موافقة وتوقيع جميع الأطراف.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkMuted
                    )
                    OutlinedTextField(
                        value = amendmentTitleInput,
                        onValueChange = { amendmentTitleInput = it },
                        label = { Text("عنوان الملحق", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("amendment_title_input")
                    )
                    OutlinedTextField(
                        value = amendmentTermsInput,
                        onValueChange = { amendmentTermsInput = it },
                        label = { Text("بنود الملحق / التعديلات", fontFamily = TajawalFontFamily, fontSize = 11.sp) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("amendment_terms_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val t = amendmentTitleInput
                        val terms = amendmentTermsInput
                        showAmendmentDialog = false
                        viewModel.createSignedAmendment(t, terms) { newId ->
                            onOpenContract(newId)
                        }
                    },
                    enabled = amendmentTitleInput.isNotBlank() && !uiState.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalAppPalette.current.primaryDark, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_create_amendment_button")
                ) {
                    Text("إنشاء الملحق", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAmendmentDialog = false }) {
                    Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }

    if (showInviteDialog && contract != null) {
        InviteCounterpartyDialog(
            contract = contract,
            isBusy = uiState.isBusy,
            onSaveAndPrepareInvite = { name, contact ->
                viewModel.sendContractInvite(name, contact)
            },
            onGenerateInviteQr = onCreateAgreementQr?.let { creator ->
                {
                    showInviteDialog = false
                    creator(QrChallengePurpose.AGREEMENT_INVITATION, contract)
                }
            },
            onDismiss = { showInviteDialog = false }
        )
    }

    if (showEditContractTagsDialog && contract != null) {
        DocumentTagEditorDialog(
            documentTitle = contract.title,
            initialCategory = contract.effectiveCategoryEnum,
            initialTags = contract.tags,
            isBusy = uiState.isBusy,
            onDismiss = { showEditContractTagsDialog = false },
            onSave = { category, tags ->
                showEditContractTagsDialog = false
                viewModel.updateContractCategorization(category, tags)
            }
        )
    }

    editingAttachmentTags?.let { att ->
        DocumentTagEditorDialog(
            documentTitle = att.fileName,
            initialCategory = att.effectiveCategoryEnum,
            initialTags = att.tags,
            isBusy = uiState.isBusy,
            onDismiss = { editingAttachmentTags = null },
            onSave = { category, tags ->
                editingAttachmentTags = null
                viewModel.updateAttachmentCategorization(att, category, tags)
            }
        )
    }

    if (showSignatureDialog && contract != null) {
        SignaturePadDialog(
            contractTitle = contract.title,
            snapshotHash = contract.snapshotHash,
            signerUid = currentUserId,
            isIdVerified = uiState.userProfile?.isIdVerified == true,
            onConfirmSign = { svgPath, sigImageBase64, sigHash ->
                showSignatureDialog = false
                onRequestStrongAuth(
                    "تأكيد التوقيع الرقمي عبر الخادم",
                    "أكد هويتك عبر Passkey أو TOTP لتثبيت توقيعك على النسخة v${contract.effectiveVersion}",
                    false,
                    com.egycloud.secureid.session.StrongAuthGrantBinding(
                        action = "CONTRACT_SIGN",
                        targetId = contract.id,
                        contractVersion = contract.effectiveVersion,
                        snapshotHash = contract.snapshotHash
                    )
                ) { grant ->
                    viewModel.signContract(svgPath, sigImageBase64, sigHash, grant.grantId)
                }
            },
            onDismiss = { showSignatureDialog = false }
        )
    }

    expiryReminderTarget?.let { target ->
        ExpiryReminderDialog(
            documentName = target.documentName,
            candidates = target.candidates,
            existingReminder = target.existingReminder,
            onDismiss = { expiryReminderTarget = null },
            onConfirm = { expiryDateIso, leadDays, sourceSnippet ->
                expiryReminderTarget = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !ReminderHelper.hasNotificationPermission(context)
                ) {
                    pendingExpirySave = PendingDetailExpirySave(
                        documentId = target.documentId,
                        documentName = target.documentName,
                        expiryDateIso = expiryDateIso,
                        leadDays = leadDays,
                        sourceSnippet = sourceSnippet
                    )
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.saveExpiryReminder(
                        context = context,
                        documentId = target.documentId,
                        documentName = target.documentName,
                        expiryDateIso = expiryDateIso,
                        leadDays = leadDays,
                        sourceSnippet = sourceSnippet
                    )
                }
            },
            onDelete = { reminderId ->
                expiryReminderTarget = null
                viewModel.deleteExpiryReminder(context, reminderId)
            }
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
                    shape = RoundedCornerShape(20.dp),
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

    val pdfReady = readyFormalPdf
    if (pdfReady != null && contract != null) {
        AlertDialog(
            onDismissRequest = { readyFormalPdf = null },
            containerColor = CardWhite,
            modifier = Modifier.testTag("formal_pdf_dialog"),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark
                    )
                    Text(
                        text = "النسخة الرسمية جاهزة للطباعة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "تم إنشاء ملف PDF رسمي بمقاس A4 من بيانات Firestore الموثّقة لعقد «${contract.title}» متضمنًا كافة البيانات الوصفية، التوقيعات البصرية وبصماتها التشفيرية، معاينات المرفقات، وسجل التدقيق الكامل.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp,
                        color = InkMuted
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LocalAppPalette.current.primaryTint,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "التوقيعات: ${uiState.signatures.size} · المرفقات: ${uiState.attachments.size} · سجل التدقيق: ${uiState.auditLogs.size}",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = LocalAppPalette.current.primaryDark,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val file = pdfReady
                                readyFormalPdf = null
                                CryptoAndPdfUtils.printPdfDocument(
                                    context = context,
                                    pdfFile = file,
                                    jobName = "اتفقنا - ${contract.title}"
                                )
                            },
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LocalAppPalette.current.primaryDark,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("print_formal_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Print,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "طباعة النسخة الرسمية (Print)",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val file = pdfReady
                                readyFormalPdf = null
                                val pdfUri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, pdfUri)
                                    putExtra(Intent.EXTRA_SUBJECT, contract.title)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "مشاركة / حفظ ملف PDF الرسمي")
                                )
                            },
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("share_formal_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                tint = LocalAppPalette.current.primaryDark,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "مشاركة / حفظ ملف PDF",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = LocalAppPalette.current.primaryDark
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { readyFormalPdf = null },
                    modifier = Modifier.testTag("close_formal_pdf_dialog_button")
                ) {
                    Text(
                        text = "إغلاق",
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        )
    }

    val scannedPdfReady = readyScannedPdf
    if (scannedPdfReady != null && contract != null) {
        AlertDialog(
            onDismissRequest = { readyScannedPdf = null },
            containerColor = CardWhite,
            modifier = Modifier.testTag("scanned_pdf_ready_dialog"),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark
                    )
                    Text(
                        text = "ملف PDF الموحد جاهز",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "تم تحويل الصور الممسوحة إلى ملف PDF واحد بمقاس A4 لسهولة المشاركة والطباعة والحفظ الرسمي.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp,
                        color = InkMuted
                    )
                    Button(
                        onClick = {
                            val file = scannedPdfReady
                            readyScannedPdf = null
                            CryptoAndPdfUtils.printPdfDocument(
                                context = context,
                                pdfFile = file,
                                jobName = "اتفقنا - مرفقات ${contract.title}"
                            )
                        },
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalAppPalette.current.primaryDark,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("print_scanned_pdf_button")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "طباعة ملف PDF",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val file = scannedPdfReady
                            readyScannedPdf = null
                            val pdfUri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, pdfUri)
                                putExtra(Intent.EXTRA_SUBJECT, "مرفقات ${contract.title}")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "مشاركة / حفظ ملف PDF الموحد")
                            )
                        },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("share_scanned_pdf_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, tint = LocalAppPalette.current.primaryDark, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "مشاركة / حفظ PDF الموحد",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = LocalAppPalette.current.primaryDark
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { readyScannedPdf = null }) {
                    Text("إغلاق", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }

    if (showDocumentScanner) {
        DocumentScannerDialog(
            initialTitle = contract?.title?.takeIf { it.isNotBlank() }?.let { "مرفق $it" }.orEmpty(),
            initialImageUri = scannerInitialUri,
            saveButtonLabel = "قص وتحسين وإرفاق بالعقد",
            onDismiss = {
                showDocumentScanner = false
                scannerInitialUri = null
            },
            onMultiPagePdfScanned = { scannedTitle, processedPdf, pdfFile ->
                showDocumentScanner = false
                scannerInitialUri = null
                viewModel.attachGeneratedPdf(scannedTitle, processedPdf, pdfFile)
                readyScannedPdf = pdfFile
            },
            onDocumentScanned = { scannedTitle, processed ->
                showDocumentScanner = false
                scannerInitialUri = null
                viewModel.attachScannedDocument(scannedTitle, processed)
            }
        )
    }
}

@Composable
private fun StatusAndLockBanner(contract: ContractRecord) {
    val status = contract.statusEnum
    val isLocked = status.isLockedForEdits
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isLocked) LocalAppPalette.current.primaryTint else NoticeAmberBg,
        border = BorderStroke(1.dp, if (isLocked) LocalAppPalette.current.primaryDark.copy(alpha = 0.25f) else NoticeAmberBorder),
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
                tint = if (isLocked) LocalAppPalette.current.primaryDark else NoticeAmberText,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "الحالة: ${status.displayLabel}",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (isLocked) LocalAppPalette.current.primaryDark else NoticeAmberText
                )
                Text(
                    text = if (isLocked) {
                        "هذا العقد مقفل ضد التعديل أو الحذف حفاظًا على سلامة التوقيعات والمرفقات. استخدم زر إنشاء ملحق للإضافات الجديدة."
                    } else if (contract.signatureCount > 0L) {
                        "توقيع جزئي قبل الاكتمال — تعديل البنود سينتقل لإصدار جديد مع حفظ التوقيعات السابقة في الأرشيف واستلزام إعادة اعتماد وتوقيع جميع الأطراف."
                    } else {
                        "يمكنك مشاركة كود الدعوة مع الطرف الآخر للمراجعة والتوقيع وإضافة المستندات."
                    },
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = if (isLocked) LocalAppPalette.current.primaryDark else NoticeAmberText
                )
            }
        }
    }
}

@Composable
private fun SharedSpaceLinkBanner(
    isProtected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.35f)),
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
                        .background(LocalAppPalette.current.primaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "المساحة المشتركة بين الطرفين",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary
                        )
                        if (isProtected) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = "محمية بالبصمة",
                                tint = LocalAppPalette.current.primaryDark,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isProtected) {
                            "مجلد محمي بالبصمة · اضغط للتحقق وعرض العقود والمستندات"
                        } else {
                            "اضغط لعرض كل العقود السابقة والمستقبلية بينكما"
                        },
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = LocalAppPalette.current.primaryDark
                    )
                }
            }
            Text(
                text = "فتح ↗",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = LocalAppPalette.current.primaryDark
            )
        }
    }
}

@Composable
private fun ContractOverviewCard(
    contract: ContractRecord,
    isBusy: Boolean,
    onEditTags: (() -> Unit)? = null,
    onCopyHash: () -> Unit,
    onSendPaymentReminder: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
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

            DocumentCategoryAndTagsRow(
                category = contract.effectiveCategoryEnum,
                tags = contract.tags,
                onEditClick = onEditTags,
                editTestTag = "edit_contract_tags_button"
            )

            contract.dueDate?.takeIf { it.isNotBlank() }?.let { due ->
                val (label, _) = AgreementFormatters.formatDueBadge(
                    due,
                    contract.statusEnum == ContractStatus.COMPLETED
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "موعد الاستحقاق: $label ($due)",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = InkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (!contract.spaceId.isNullOrBlank() &&
                        contract.memberUids.size == 2 &&
                        contract.statusEnum != ContractStatus.COMPLETED
                    ) {
                        OutlinedButton(
                            onClick = onSendPaymentReminder,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("send_contract_payment_reminder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = LocalAppPalette.current.primaryDark,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "تذكير للطرفين",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = LocalAppPalette.current.primaryDark
                            )
                        }
                    }
                }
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
                        tint = LocalAppPalette.current.primaryDark,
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
    isCreator: Boolean,
    onCopyCode: () -> Unit,
    onOpenInviteFlow: () -> Unit,
    onShareInvite: () -> Unit
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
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
            if (contract.requireFreshApproval) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryTint
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Approval,
                            contentDescription = null,
                            tint = palette.primaryDark,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "يشترط مصادقة حديثة وموافقة صريحة على النسخة الحالية قبل التوقيع",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = palette.primaryDark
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
                    color = palette.primaryTint,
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
                                color = palette.primaryDark
                            )
                            Text(
                                text = contract.inviteCode,
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = palette.primaryDark
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "نسخ كود الدعوة",
                            tint = palette.primaryDark,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Button(
                    onClick = if (isCreator) onOpenInviteFlow else onShareInvite,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(if (isCreator) "open_invite_flow_button" else "share_invite_detail_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCreator) "دعوة بالبريد / الهاتف" else "مشاركة الرابط",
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
private fun AgreementIntegrityAndApprovalCard(
    contract: ContractRecord,
    approvals: List<AgreementApprovalRecord>,
    isCurrentUserApprovalValid: Boolean,
    hasSupersededApproval: Boolean,
    isBusy: Boolean,
    onRecordExplicitApproval: () -> Unit,
    onCreateAgreementQr: ((QrChallengePurpose, ContractRecord) -> Unit)?,
    onVerifyAuthenticity: ((String) -> Unit)?
) {
    val palette = LocalAppPalette.current
    val validCount = approvals.count {
        it.snapshotHash == contract.snapshotHash &&
            it.version == contract.effectiveVersion &&
            it.status == "ACTIVE"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agreement_integrity_approval_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Rounded.Approval,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "الموافقة الصريحة وسلامة النسخة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = InkPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryTint
                ) {
                    Text(
                        text = "v${contract.effectiveVersion} · $validCount موافقة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = palette.primaryDark,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = when {
                    isCurrentUserApprovalValid ->
                        "تم تسجيل موافقتك الصريحة على هذه النسخة (v${contract.effectiveVersion}) ومطابقتها لبصمة SHA-256."
                    hasSupersededApproval ->
                        "تغيرت بنود العقد منذ موافقتك السابقة — يُبطل النظام الموافقة القديمة تلقائيًا ويلزم إعادة الاعتماد."
                    else ->
                        "سجّل موافقتك الصريحة المرتبطة بالبصمة التشفيرية لهذا الإصدار أو شارك رمز QR ديناميكي مع الطرف الآخر."
                },
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = if (isCurrentUserApprovalValid) LocalAppPalette.current.primaryDark else InkDetails,
                lineHeight = 18.sp
            )

            contract.authenticityRefCode?.takeIf { it.isNotBlank() }?.let { refCode ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, BorderLine),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onVerifyAuthenticity?.invoke(refCode) }
                        .testTag("verify_authenticity_ref_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مرجع الوثوقية: $refCode",
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primaryDark
                            )
                            Text(
                                text = "اضغط للتحقق من شهادة سلامة النسخة وبصمتها",
                                fontFamily = TajawalFontFamily,
                                fontSize = 10.sp,
                                color = InkMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "فحص شهادة الوثوقية",
                            tint = palette.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!isCurrentUserApprovalValid && contract.statusEnum != ContractStatus.COMPLETED) {
                Button(
                    onClick = onRecordExplicitApproval,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("record_explicit_approval_button")
                ) {
                    Icon(Icons.Rounded.Approval, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasSupersededApproval) {
                            "تجديد الموافقة الصريحة على v${contract.effectiveVersion}"
                        } else {
                            "اعتماد وموافقة صريحة (بمصادقة حديثة)"
                        },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            if (onCreateAgreementQr != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCreateAgreementQr(QrChallengePurpose.AGREEMENT_APPROVAL, contract) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_approval_button")
                    ) {
                        Icon(Icons.Outlined.QrCode2, null, tint = palette.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("QR موافقة", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = palette.primary)
                    }

                    OutlinedButton(
                        onClick = { onCreateAgreementQr(QrChallengePurpose.IN_PERSON_CONFIRMATION, contract) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_in_person_button")
                    ) {
                        Icon(Icons.Outlined.QrCode2, null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("QR تقابل حضوري", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = InkPrimary)
                    }

                    OutlinedButton(
                        onClick = { onCreateAgreementQr(QrChallengePurpose.AGREEMENT_AUTHENTICITY, contract) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("qr_authenticity_button")
                    ) {
                        Icon(Icons.Outlined.QrCode2, null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("QR وثوقية", fontFamily = TajawalFontFamily, fontSize = 11.sp, color = InkPrimary)
                    }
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
    supersededSignatureCount: Int = 0,
    alreadySigned: Boolean,
    isIdVerified: Boolean,
    isCurrentUserApprovalValid: Boolean,
    isBusy: Boolean,
    onRequestExplicitApproval: () -> Unit,
    onOpenSignaturePad: () -> Unit,
    onOpenIdentityVerification: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val requiresFreshApprovalGate = (contract.requireFreshApproval || contract.signatureCount >= 1L) &&
        !isCurrentUserApprovalValid

    Surface(
        shape = RoundedCornerShape(20.dp),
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
                if (!isIdVerified) {
                    Text(
                        text = "فحص الهوية المحلي (اختياري) ↑",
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

            if (supersededSignatureCount > 0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NoticeAmberBg,
                    border = BorderStroke(1.dp, NoticeAmberBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "تم تعديل بنود أو مرفقات الاتفاق إلى الإصدار v${contract.effectiveVersion}. تم استبعاد $supersededSignatureCount توقيع قديم ويجب على جميع الأطراف إعادة الاعتماد والتوقيع على النسخة الجديدة.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = NoticeAmberText,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (signatures.isEmpty()) {
                Text(
                    text = "لم يتم توقيع النسخة الحالية (v${contract.effectiveVersion}) من هذا العقد بعد.",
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
                                            color = LocalAppPalette.current.primaryTint
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PhoneAndroid,
                                                    contentDescription = null,
                                                    tint = LocalAppPalette.current.primaryDark,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "موثّق: ${sig.verifiedPhone}",
                                                    fontFamily = DmSansFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp,
                                                    color = LocalAppPalette.current.primaryDark
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sig.verificationStatus == "verified_id_selfie") {
                                            LocalAppPalette.current.primaryTint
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
                                                    LocalAppPalette.current.primaryDark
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
                                                    LocalAppPalette.current.primaryDark
                                                } else {
                                                    InkMuted
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            val sigContext = LocalContext.current
                            val sigBitmap = remember(sig.signatureImageBase64) {
                                sig.signatureImageBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                                    runCatching {
                                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                    }.getOrNull()
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(82.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                            ) {
                                if (sigBitmap != null) {
                                    Image(
                                        bitmap = sigBitmap.asImageBitmap(),
                                        contentDescription = "صورة توقيع ${sig.signerName}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp)
                                            .testTag("signature_image_${sig.userId}")
                                    )
                                } else {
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
                            }

                            val displaySigHash = sig.signatureHash.ifBlank { sig.contractHashAtSigning }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SoftSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        copyToClipboard(sigContext, "Signature SHA-256", displaySigHash)
                                    }
                                    .testTag("signature_hash_badge_${sig.userId}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (sigBitmap != null) {
                                                "بصمة التوقيع المرئي (SHA-256)"
                                            } else {
                                                "بصمة التوقيع الرقمي (SHA-256)"
                                            },
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = displaySigHash,
                                            fontFamily = DmSansFontFamily,
                                            fontSize = 9.5.sp,
                                            color = InkMuted,
                                            maxLines = 1
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = "نسخ بصمة التوقيع",
                                        tint = LocalAppPalette.current.primaryDark,
                                        modifier = Modifier.size(14.dp)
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
                if (requiresFreshApprovalGate) {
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
                                text = "يتطلب هذا العقد اعتماد موافقتك الصريحة على النسخة v${contract.effectiveVersion} بمصادقة حديثة قبل التوقيع.",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = NoticeAmberText
                            )
                            OutlinedButton(
                                onClick = onRequestExplicitApproval,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NoticeAmberText.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("approve_before_sign_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Approval,
                                    contentDescription = null,
                                    tint = NoticeAmberText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "اعتماد الموافقة الصريحة الآن",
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
                    enabled = !isBusy && !requiresFreshApprovalGate,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LocalAppPalette.current.primaryDark,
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
                        text = if (requiresFreshApprovalGate) {
                            "أكمل الموافقة الصريحة لفتح التوقيع"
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
    selectedCategory: DocumentCategory?,
    docExpiryCandidates: Map<String, List<ExtractedExpiryDateCandidate>>,
    expiryReminders: List<ContractExpiryReminder>,
    isPrivateDocsProtected: Boolean,
    isPrivateDocsUnlocked: Boolean,
    isBusy: Boolean,
    onSelectCategory: (DocumentCategory?) -> Unit,
    onEditAttachmentTags: (ContractAttachment) -> Unit,
    onCaptureCamera: () -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onUnlockAttachments: () -> Unit,
    onPreviewAttachment: (ContractAttachment) -> Unit,
    onOpenAttachmentExpiryReminder: (ContractAttachment) -> Unit,
    onExportScannedAsPdf: () -> Unit,
    onDeleteAttachment: (ContractAttachment) -> Unit
) {
    val unlocked = !contract.statusEnum.isLockedForEdits
    val attachmentCategoryCounts = remember(attachments) {
        attachments.groupingBy { it.effectiveCategoryEnum }.eachCount()
    }
    val filteredAttachments = remember(attachments, selectedCategory) {
        if (selectedCategory == null) attachments else attachments.filter { it.effectiveCategoryEnum == selectedCategory }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "المستندات والمرفقات المصورة (${attachments.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = InkPrimary
                )
                if (isPrivateDocsProtected) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LocalAppPalette.current.primaryTint
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = null,
                                tint = LocalAppPalette.current.primaryDark,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "محمي بالبصمة",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = LocalAppPalette.current.primaryDark
                            )
                        }
                    }
                }
            }

            if (unlocked) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCaptureCamera,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("capture_doc_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = LocalAppPalette.current.primaryDark,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "مسح عقد / هوية (CameraX)",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = LocalAppPalette.current.primaryDark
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
                            text = "اختيار وقص صورة",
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

            val hasPreviewableAttachments = attachments.any { !it.previewBase64.isNullOrBlank() }
            if (hasPreviewableAttachments && (!isPrivateDocsProtected || isPrivateDocsUnlocked)) {
                OutlinedButton(
                    onClick = onExportScannedAsPdf,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("export_attachments_pdf_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "تحويل الصور الممسوحة إلى PDF واحد للمشاركة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = LocalAppPalette.current.primaryDark
                    )
                }
            }

            if (attachments.isEmpty()) {
                Text(
                    text = "لا توجد مستندات مرفقة بعد. يمكنك مسح العقود أو البطاقات عبر CameraX مع القص والتحسين التلقائي.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted
                )
            } else if (isPrivateDocsProtected && !isPrivateDocsUnlocked) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SoftSurface,
                    border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = LocalAppPalette.current.primaryDark,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "المرفقات (${attachments.size}) محمية بالبصمة",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = InkPrimary
                        )
                        Button(
                            onClick = onUnlockAttachments,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LocalAppPalette.current.primaryDark,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("unlock_contract_attachments_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "فتح المرفقات بالبصمة / الوجه",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                if (attachments.isNotEmpty()) {
                    DocumentCategoryFilterBar(
                        selectedCategory = selectedCategory,
                        categoryCounts = attachmentCategoryCounts,
                        availableTags = emptyList(),
                        selectedTag = null,
                        onCategorySelected = onSelectCategory,
                        onTagSelected = {},
                        totalCount = attachments.size,
                        testTagPrefix = "detail_att_category"
                    )
                }
                filteredAttachments.forEach { att ->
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
                                DocumentCategoryAndTagsRow(
                                    category = att.effectiveCategoryEnum,
                                    tags = att.tags,
                                    maxTags = 3,
                                    onEditClick = if (unlocked) {
                                        { onEditAttachmentTags(att) }
                                    } else {
                                        null
                                    },
                                    editTestTag = "edit_attachment_tags_${att.id}",
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                if (!att.extractedText.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DocumentScanner,
                                            contentDescription = "نص مستخرج بالـ OCR",
                                            tint = LocalAppPalette.current.primaryDark,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "نص مفهرس بالـ OCR (${att.extractedText.length} حرف)",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp,
                                            color = LocalAppPalette.current.primaryDark
                                        )
                                    }
                                }

                                val attCandidates = docExpiryCandidates[att.id].orEmpty()
                                val attReminder = expiryReminders.firstOrNull { it.documentId == att.id }
                                if (attCandidates.isNotEmpty() || attReminder != null) {
                                    val label = if (attReminder != null) {
                                        "تذكير الانتهاء: ${attReminder.expiryDateIso} ✓"
                                    } else {
                                        "انتهاء مرصود (${attCandidates.first().isoDate}) · تعيين تذكير"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (attReminder != null) LocalAppPalette.current.primaryTint else NoticeAmberBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (attReminder != null) LocalAppPalette.current.primaryDark.copy(alpha = 0.35f) else NoticeAmberBorder
                                        ),
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .minimumInteractiveComponentSize()
                                            .clickable { onOpenAttachmentExpiryReminder(att) }
                                            .testTag("attachment_expiry_reminder_${att.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (attReminder != null) {
                                                    Icons.Rounded.NotificationsActive
                                                } else {
                                                    Icons.Rounded.AlarmAdd
                                                },
                                                contentDescription = "تذكير انتهاء العقد",
                                                tint = if (attReminder != null) LocalAppPalette.current.primaryDark else NoticeAmberText,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = label,
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                color = if (attReminder != null) LocalAppPalette.current.primaryDark else NoticeAmberText
                                            )
                                        }
                                    }
                                }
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contract_audit_trail_card")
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
                    tint = LocalAppPalette.current.primaryDark,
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
                ContractAuditSeparatedSection(logs = logs)
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}
