package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractStatus
import com.example.data.DocumentCategory
import com.example.data.PaymentMemo
import com.example.data.PaymentMemoStatus
import com.example.data.SharedSpace
import com.example.data.SpaceActivityEventType
import com.example.data.SpaceActivityLog
import com.example.data.SpaceDocument
import com.example.data.SpacePaymentReminder
import com.example.notifications.ReminderHelper
import com.example.ui.ContractsHomeUiState
import com.example.ui.ContractsViewModel
import com.example.ui.SharedSpaceUiState
import com.example.ui.SharedSpaceViewModel
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.components.ContractCard
import com.example.ui.components.ContractFormContent
import com.example.ui.components.DocumentAnnotationDialog
import com.example.ui.components.DocumentCategoryAndTagsRow
import com.example.ui.components.DocumentCategoryFilterBar
import com.example.ui.components.DocumentCategoryTagSelector
import com.example.ui.components.DocumentScannerDialog
import com.example.ui.components.DocumentTagEditorDialog
import com.example.ui.components.ExpiryReminderDialog
import com.example.ui.components.OfflineCacheBanner
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.DueSoonColor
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
import com.example.util.AgreementFormatters
import com.example.util.CryptoAndPdfUtils
import com.example.util.DueUrgency
import com.example.util.ExtractedExpiryDateCandidate
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

private data class PendingSpaceExpirySave(
    val doc: SpaceDocument,
    val expiryDateIso: String,
    val leadDays: Int,
    val sourceSnippet: String?
)

private enum class SharedSpaceTab(val label: String) {
    CONTRACTS("العقود"),
    PAYMENT_MEMOS("مذكرات الدفع"),
    DOCUMENTS("المستندات"),
    ACTIVITY_LOG("سجل النشاط")
}

private enum class SpaceContractFilter(val label: String) {
    ALL("الكل"),
    ACTIVE("نشطة"),
    DUE_SOON("قريبة الاستحقاق"),
    COMPLETED("مكتملة")
}

private enum class SpaceActivityFilter(val label: String, val categoryKey: String?) {
    ALL("الكل", null),
    DOCUMENTS("المستندات والأختام", "DOCUMENTS"),
    SIGNATURES("التوقيعات", "SIGNATURES"),
    VIEWS("سجل المشاهدات", "VIEWS"),
    PAYMENTS("المالية", "PAYMENTS"),
    CONTRACTS("العقود", "CONTRACTS")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SharedSpaceScreen(
    spaceId: String,
    currentUserId: String,
    homeUiState: ContractsHomeUiState,
    spaceUiState: SharedSpaceUiState,
    contractsViewModel: ContractsViewModel,
    spaceViewModel: SharedSpaceViewModel,
    defaultRequireFreshApproval: Boolean,
    isPrivateDocsProtected: Boolean = false,
    isPrivateDocsUnlocked: Boolean = true,
    onVerifySensitiveAccess: (title: String, subtitle: String, onGranted: () -> Unit) -> Unit = { _, _, onGranted -> onGranted() },
    onOpenContractDetail: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val snackbarHostState = remember { SnackbarHostState() }

    val space: SharedSpace? = spaceUiState.space ?: homeUiState.spaces.firstOrNull { it.id == spaceId }
    val partnerUid = space?.partnerUidFor(currentUserId)

    val spaceContracts = remember(homeUiState.allContracts, spaceId, partnerUid) {
        homeUiState.allContracts.filter { c ->
            c.spaceId == spaceId ||
                (partnerUid != null && c.memberUids.size == 2 && c.memberUids.contains(partnerUid))
        }
    }

    var selectedTab by remember { mutableStateOf(SharedSpaceTab.CONTRACTS) }
    var spaceContractQuery by remember { mutableStateOf("") }
    var spaceContractFilter by remember { mutableStateOf(SpaceContractFilter.ALL) }
    var spaceContractDate by remember { mutableStateOf<String?>(null) }
    var showSpaceContractDatePicker by remember { mutableStateOf(false) }
    var showPaymentMemoDialog by remember { mutableStateOf(false) }
    var docTitleInput by remember { mutableStateOf("") }
    var docUploadCategory by remember { mutableStateOf(DocumentCategory.GENERAL) }
    var docUploadTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var editingDocTags by remember { mutableStateOf<SpaceDocument?>(null) }
    var previewDocument by remember { mutableStateOf<SpaceDocument?>(null) }
    var showDocumentScanner by remember { mutableStateOf(false) }
    var scannerInitialUri by remember { mutableStateOf<Uri?>(null) }
    var readySpacePdfFile by remember { mutableStateOf<File?>(null) }
    var activityFilter by remember { mutableStateOf(SpaceActivityFilter.ALL) }
    var activityQuery by remember { mutableStateOf("") }
    var expiryReminderDoc by remember { mutableStateOf<SpaceDocument?>(null) }
    var pendingSpaceExpirySave by remember { mutableStateOf<PendingSpaceExpirySave?>(null) }

    val spaceNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val pending = pendingSpaceExpirySave
        pendingSpaceExpirySave = null
        if (pending != null) {
            spaceViewModel.saveDocumentExpiryReminder(
                context = context,
                doc = pending.doc,
                expiryDateIso = pending.expiryDateIso,
                leadDays = pending.leadDays,
                sourceSnippet = pending.sourceSnippet
            )
        }
    }

    LaunchedEffect(space?.id, space?.memberUids?.size) {
        spaceViewModel.recordSpaceViewedIfNeeded(space)
    }

    val filteredSpaceContracts = remember(
        spaceContracts,
        spaceContractQuery,
        spaceContractFilter,
        spaceContractDate
    ) {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val q = spaceContractQuery.trim().lowercase()
        val exactDate = spaceContractDate?.trim()?.takeIf { it.isNotBlank() }

        spaceContracts.filter { contract ->
            val matchesFilter = when (spaceContractFilter) {
                SpaceContractFilter.ALL -> true
                SpaceContractFilter.ACTIVE -> contract.statusEnum != ContractStatus.COMPLETED
                SpaceContractFilter.DUE_SOON -> {
                    val delta = AgreementFormatters.dayDelta(contract.dueDate)
                    contract.statusEnum != ContractStatus.COMPLETED && delta != null && delta <= 7L
                }
                SpaceContractFilter.COMPLETED -> contract.statusEnum == ContractStatus.COMPLETED
            }
            val createdIso = contract.createdAt?.toDate()?.let { isoFmt.format(it) }
            val updatedIso = contract.updatedAt?.toDate()?.let { isoFmt.format(it) }
            val matchesDate = if (exactDate == null) {
                true
            } else {
                contract.dueDate == exactDate || createdIso == exactDate || updatedIso == exactDate
            }
            val matchesQuery = if (q.isEmpty()) {
                true
            } else {
                listOfNotNull(
                    contract.title,
                    contract.creatorName,
                    contract.invitedPartyName,
                    contract.inviteCode,
                    contract.typeEnum.displayLabel,
                    contract.statusEnum.displayLabel,
                    contract.dueDate,
                    AgreementFormatters.formatDate(contract.dueDate).takeIf { it.isNotBlank() },
                    createdIso,
                    updatedIso
                ).joinToString(" ").lowercase().contains(q)
            }
            matchesFilter && matchesDate && matchesQuery
        }
    }

    LaunchedEffect(spaceUiState.snackbarMessage) {
        val msg = spaceUiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        spaceViewModel.consumeSnackbar()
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
            val title = docTitleInput.ifBlank { "ملف PDF مشترك" }
            val cat = docUploadCategory
            val tags = docUploadTags
            docTitleInput = ""
            docUploadTags = emptyList()
            spaceViewModel.addDocumentPdf(context, uri, title, category = cat, tags = tags)
        }
    }

    val activeCount = spaceContracts.count { it.statusEnum != ContractStatus.COMPLETED }
    val completedCount = spaceContracts.count { it.statusEnum == ContractStatus.COMPLETED }
    val pendingMemosCount = spaceUiState.paymentMemos.count { it.statusEnum == PaymentMemoStatus.PENDING }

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
                                .testTag("space_back_button")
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
                            text = space?.title ?: "المساحة المشتركة",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
                        .widthIn(max = 860.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (spaceUiState.isBusy) {
                        item {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = palette.primary
                            )
                        }
                    }

                    if (spaceUiState.isOfflineMode) {
                        item {
                            OfflineCacheBanner(visible = true)
                        }
                    }

                    // Space Header Card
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
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(palette.primaryTint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Groups,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = space?.title ?: "مساحة مشتركة بين الطرفين",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 18.sp,
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "مساحة سحابية حصرية لتبادل العقود والمستندات ومذكرات الدفع",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 12.sp,
                                            color = InkMuted
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.softSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fingerprint,
                                            contentDescription = null,
                                            tint = palette.primaryDark,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "المعرّف الفريد للطرفين: $spaceId",
                                            fontFamily = DmSansFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (space != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        space.partyNames.forEachIndexed { idx, name ->
                                            val email = space.partyEmails.getOrNull(idx).orEmpty()
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = palette.softSurface,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text(
                                                        text = name,
                                                        fontFamily = TajawalFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = InkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (email.isNotBlank()) {
                                                        Text(
                                                            text = email,
                                                            fontFamily = TajawalFontFamily,
                                                            fontSize = 10.sp,
                                                            color = InkMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.primaryTint
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CloudDone,
                                                contentDescription = null,
                                                tint = palette.primaryDark,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "العقود: ${spaceContracts.size} (نشط $activeCount · مكتمل $completedCount)",
                                                fontFamily = TajawalFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = palette.primaryDark
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.secondaryTint
                                    ) {
                                        Text(
                                            text = "مذكرات دفع مستحقة: $pendingMemosCount",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = palette.secondaryFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.tertiaryTint
                                    ) {
                                        Text(
                                            text = "المستندات: ${spaceUiState.documents.size}",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = palette.tertiaryFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4-Tab Scrollable Segmented Bar
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.filterTrack,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SharedSpaceTab.entries.forEach { tab ->
                                    val selected = tab == selectedTab
                                    val count = when (tab) {
                                        SharedSpaceTab.CONTRACTS -> spaceContracts.size
                                        SharedSpaceTab.PAYMENT_MEMOS -> spaceUiState.paymentMemos.size
                                        SharedSpaceTab.DOCUMENTS -> spaceUiState.documents.size
                                        SharedSpaceTab.ACTIVITY_LOG -> spaceUiState.activityLogs.size
                                    }
                                    Box(
                                        modifier = Modifier
                                            .widthIn(min = 104.dp)
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) palette.surface else Color.Transparent)
                                            .clickable { selectedTab = tab }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("space_tab_${tab.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${tab.label} ($count)",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            color = if (selected) palette.primaryDark else InkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tab Content
                    item {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "space_tab_content"
                        ) { tab ->
                            when (tab) {
                                SharedSpaceTab.CONTRACTS -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        if (space != null) {
                                            Button(
                                                onClick = {
                                                    contractsViewModel.openNewFormForSpace(
                                                        space = space,
                                                        openSheet = true,
                                                        defaultRequireFreshApproval = defaultRequireFreshApproval
                                                    )
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primary,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(13.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("space_new_contract_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "عقد جديد بينكما في هذه المساحة",
                                                    fontFamily = TajawalFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                            }
                                        }

                                        if (spaceContracts.isNotEmpty()) {
                                            OutlinedTextField(
                                                value = spaceContractQuery,
                                                onValueChange = { spaceContractQuery = it },
                                                placeholder = {
                                                    Text(
                                                        text = "ابحث باسم العقد أو الطرف أو الكود أو التاريخ...",
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 12.sp,
                                                        color = InkPlaceholder,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Search,
                                                        contentDescription = "بحث في عقود المساحة",
                                                        tint = palette.primary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (spaceContractQuery.isNotEmpty()) {
                                                        IconButton(
                                                            onClick = { spaceContractQuery = "" },
                                                            modifier = Modifier
                                                                .minimumInteractiveComponentSize()
                                                                .testTag("space_contracts_search_clear")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "مسح البحث",
                                                                tint = InkMuted,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                singleLine = true,
                                                shape = RoundedCornerShape(11.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = palette.surface,
                                                    unfocusedContainerColor = palette.surface,
                                                    focusedBorderColor = palette.primary,
                                                    unfocusedBorderColor = palette.cardBorder,
                                                    focusedTextColor = InkPrimary,
                                                    unfocusedTextColor = InkPrimary
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("space_contracts_search_input")
                                            )

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                SpaceContractFilter.entries.forEach { f ->
                                                    val selected = f == spaceContractFilter
                                                    FilterChip(
                                                        selected = selected,
                                                        onClick = { spaceContractFilter = f },
                                                        label = {
                                                            Text(
                                                                text = f.label,
                                                                fontFamily = TajawalFontFamily,
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                                fontSize = 12.sp
                                                            )
                                                        },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = palette.primaryTint,
                                                            selectedLabelColor = palette.primaryDark,
                                                            containerColor = palette.surface,
                                                            labelColor = InkMuted
                                                        ),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("space_contracts_filter_${f.name.lowercase()}")
                                                    )
                                                }

                                                val hasDate = !spaceContractDate.isNullOrBlank()
                                                FilterChip(
                                                    selected = hasDate,
                                                    onClick = { showSpaceContractDatePicker = true },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DateRange,
                                                            contentDescription = null,
                                                            tint = if (hasDate) palette.primaryDark else palette.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    },
                                                    label = {
                                                        val formatted = spaceContractDate?.let { AgreementFormatters.formatDate(it).ifBlank { it } }
                                                        Text(
                                                            text = formatted ?: "التاريخ",
                                                            fontFamily = TajawalFontFamily,
                                                            fontWeight = if (hasDate) FontWeight.Bold else FontWeight.Medium,
                                                            fontSize = 12.sp
                                                        )
                                                    },
                                                    trailingIcon = if (hasDate) {
                                                        {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "إزالة التاريخ",
                                                                tint = palette.primaryDark,
                                                                modifier = Modifier
                                                                    .size(16.dp)
                                                                    .clickable { spaceContractDate = null }
                                                            )
                                                        }
                                                    } else {
                                                        null
                                                    },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = palette.primaryTint,
                                                        selectedLabelColor = palette.primaryDark,
                                                        containerColor = palette.surface,
                                                        labelColor = InkMuted
                                                    ),
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("space_contracts_date_picker_chip")
                                                )
                                            }
                                        }

                                        if (spaceContracts.isEmpty()) {
                                            EmptySpaceSectionCard(
                                                text = "لا توجد عقود مسجلة في هذه المساحة بعد."
                                            )
                                        } else if (filteredSpaceContracts.isEmpty()) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = palette.surface,
                                                border = BorderStroke(1.dp, BorderLine),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(16.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "لا توجد عقود تطابق بحثك أو التصفية المحددة.",
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 13.sp,
                                                        color = InkMuted
                                                    )
                                                    TextButton(
                                                        onClick = {
                                                            spaceContractQuery = ""
                                                            spaceContractFilter = SpaceContractFilter.ALL
                                                            spaceContractDate = null
                                                        },
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("space_contracts_clear_filters_button")
                                                    ) {
                                                        Text(
                                                            text = "عرض كل عقود المساحة",
                                                            fontFamily = TajawalFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            color = palette.primaryDark
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            filteredSpaceContracts.forEach { contract ->
                                                ContractCard(
                                                    contract = contract,
                                                    currentUserId = currentUserId,
                                                    onOpenDetail = { onOpenContractDetail(contract.id) },
                                                    onShareInvite = {
                                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(
                                                                Intent.EXTRA_TEXT,
                                                                AgreementFormatters.buildInviteShareText(contract)
                                                            )
                                                        }
                                                        context.startActivity(
                                                            Intent.createChooser(intent, context.getString(R.string.action_share))
                                                        )
                                                    },
                                                    onEditDraft = { contractsViewModel.openEditForm(contract, openSheet = true) },
                                                    onDeleteDraft = { contractsViewModel.requestDeleteDraft(contract) }
                                                )
                                            }
                                        }

                                        if (showSpaceContractDatePicker) {
                                            val pickerState = rememberDatePickerState()
                                            DatePickerDialog(
                                                onDismissRequest = { showSpaceContractDatePicker = false },
                                                confirmButton = {
                                                    TextButton(
                                                        onClick = {
                                                            pickerState.selectedDateMillis?.let { millis ->
                                                                val ld = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                                                spaceContractDate = ld.toString()
                                                            }
                                                            showSpaceContractDatePicker = false
                                                        }
                                                    ) {
                                                        Text("تطبيق", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                                                    }
                                                },
                                                dismissButton = {
                                                    TextButton(onClick = { showSpaceContractDatePicker = false }) {
                                                        Text("إلغاء", fontFamily = TajawalFontFamily)
                                                    }
                                                }
                                            ) {
                                                DatePicker(state = pickerState)
                                            }
                                        }
                                    }
                                }

                                SharedSpaceTab.PAYMENT_MEMOS -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        if (space != null) {
                                            Button(
                                                onClick = { showPaymentMemoDialog = true },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.primary,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(13.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("space_add_memo_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Payments,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "إضافة مذكرة دفع / قسط جديد",
                                                    fontFamily = TajawalFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                            }
                                        }

                                        PaymentReminderMonitorCard(
                                            contracts = spaceContracts,
                                            reminders = spaceUiState.paymentReminders,
                                            isBusy = spaceUiState.isBusy,
                                            onSendContractReminder = { contract ->
                                                spaceViewModel.sendReminderForContract(contract)
                                            }
                                        )

                                        if (spaceUiState.paymentMemos.isEmpty()) {
                                            EmptySpaceSectionCard(
                                                text = "لا توجد مذكرات دفع أو أقساط مسجلة بينكما بعد."
                                            )
                                        } else {
                                            spaceUiState.paymentMemos.forEach { memo ->
                                                PaymentMemoCard(
                                                    memo = memo,
                                                    currentUserId = currentUserId,
                                                    isBusy = spaceUiState.isBusy,
                                                    onMarkPaid = { spaceViewModel.markPaymentMemoPaid(memo) },
                                                    onSendReminder = { spaceViewModel.sendReminderForMemo(memo) },
                                                    onDelete = { spaceViewModel.deletePaymentMemo(memo) }
                                                )
                                            }
                                        }
                                    }
                                }

                                SharedSpaceTab.DOCUMENTS -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = palette.surface.copy(alpha = 0.96f),
                                            border = BorderStroke(1.dp, palette.cardBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.FolderShared,
                                                        contentDescription = null,
                                                        tint = palette.primary
                                                    )
                                                    Text(
                                                        text = "رفع مستند أو إيصال للمساحة المشتركة",
                                                        fontFamily = TajawalFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        color = InkPrimary
                                                    )
                                                }

                                                OutlinedTextField(
                                                    value = docTitleInput,
                                                    onValueChange = { docTitleInput = it },
                                                    label = {
                                                        Text(
                                                            text = "عنوان المستند (اختياري)",
                                                            fontFamily = TajawalFontFamily,
                                                            fontSize = 12.sp
                                                        )
                                                    },
                                                    placeholder = {
                                                        Text(
                                                            text = "مثال: إيصال تحويل بنكي / صورة بطاقة",
                                                            fontFamily = TajawalFontFamily,
                                                            fontSize = 12.sp,
                                                            color = InkPlaceholder
                                                        )
                                                    },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(11.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = FieldBg,
                                                        unfocusedContainerColor = FieldBg,
                                                        focusedBorderColor = palette.primary,
                                                        unfocusedBorderColor = BorderLine
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("space_doc_title_input")
                                                )

                                                DocumentCategoryTagSelector(
                                                    selectedCategory = docUploadCategory,
                                                    selectedTags = docUploadTags,
                                                    onCategorySelected = { docUploadCategory = it },
                                                    onTagsChanged = { docUploadTags = it },
                                                    compact = true
                                                )

                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Button(
                                                        onClick = {
                                                            scannerInitialUri = null
                                                            showDocumentScanner = true
                                                        },
                                                        enabled = !spaceUiState.isBusy,
                                                        shape = RoundedCornerShape(10.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = palette.primary,
                                                            contentColor = Color.White
                                                        ),
                                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                                        modifier = Modifier.testTag("space_capture_doc_button")
                                                    ) {
                                                        Icon(Icons.Rounded.DocumentScanner, null, modifier = Modifier.size(17.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text("مسح عقد أو هوية (CameraX)", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                    }

                                                    OutlinedButton(
                                                        onClick = {
                                                            photoPickerLauncher.launch(
                                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                            )
                                                        },
                                                        enabled = !spaceUiState.isBusy,
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(1.dp, palette.cardBorder),
                                                        modifier = Modifier.testTag("space_pick_image_button")
                                                    ) {
                                                        Icon(Icons.Outlined.PhotoLibrary, null, tint = InkPrimary, modifier = Modifier.size(17.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text("اختيار وقص صورة", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = InkPrimary)
                                                    }

                                                    OutlinedButton(
                                                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                                        enabled = !spaceUiState.isBusy,
                                                        shape = RoundedCornerShape(10.dp),
                                                        border = BorderStroke(1.dp, palette.cardBorder),
                                                        modifier = Modifier.testTag("space_pick_pdf_button")
                                                    ) {
                                                        Icon(Icons.Outlined.PictureAsPdf, null, tint = InkPrimary, modifier = Modifier.size(17.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text("رفع PDF", fontFamily = TajawalFontFamily, fontSize = 12.sp, color = InkPrimary)
                                                    }
                                                }
                                            }
                                        }

                                        if (spaceUiState.documents.isNotEmpty() && (!isPrivateDocsProtected || isPrivateDocsUnlocked)) {
                                            OutlinedTextField(
                                                value = spaceUiState.docSearchQuery,
                                                onValueChange = spaceViewModel::onDocSearchQueryChange,
                                                placeholder = {
                                                    Text(
                                                        text = "ابحث بكلمات داخل نص المستندات الممسوحة أو اسم الملف...",
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 12.sp,
                                                        color = InkPlaceholder,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Search,
                                                        contentDescription = "بحث في نصوص المستندات",
                                                        tint = palette.primary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (spaceUiState.docSearchQuery.isNotEmpty()) {
                                                        IconButton(
                                                            onClick = { spaceViewModel.onDocSearchQueryChange("") },
                                                            modifier = Modifier
                                                                .minimumInteractiveComponentSize()
                                                                .testTag("space_docs_search_clear")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "مسح البحث",
                                                                tint = InkMuted,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                singleLine = true,
                                                shape = RoundedCornerShape(11.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = palette.surface,
                                                    unfocusedContainerColor = palette.surface,
                                                    focusedBorderColor = palette.primary,
                                                    unfocusedBorderColor = palette.cardBorder,
                                                    focusedTextColor = InkPrimary,
                                                    unfocusedTextColor = InkPrimary
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("space_docs_search_input")
                                            )

                                            DocumentCategoryFilterBar(
                                                selectedCategory = spaceUiState.selectedDocCategory,
                                                categoryCounts = spaceUiState.docCategoryCounts,
                                                availableTags = spaceUiState.availableDocTags,
                                                selectedTag = spaceUiState.selectedDocTag,
                                                onCategorySelected = spaceViewModel::onDocCategorySelected,
                                                onTagSelected = spaceViewModel::onDocTagSelected,
                                                totalCount = spaceUiState.documents.size,
                                                testTagPrefix = "space_doc_category"
                                            )

                                            val previewDocCount = spaceUiState.filteredDocuments.count { !it.previewBase64.isNullOrBlank() }
                                            if (previewDocCount > 0) {
                                                OutlinedButton(
                                                    onClick = {
                                                        onVerifySensitiveAccess(
                                                            "تصدير مستندات المساحة كـ PDF واحد",
                                                            "تحقق بالبصمة أو الوجه لتحويل المستندات الممسوحة إلى ملف PDF موحّد"
                                                        ) {
                                                            spaceViewModel.exportScannedDocsAsPdf(
                                                                context = context,
                                                                docs = spaceUiState.filteredDocuments
                                                            ) { pdfFile ->
                                                                readySpacePdfFile = pdfFile
                                                            }
                                                        }
                                                    },
                                                    enabled = !spaceUiState.isBusy,
                                                    shape = RoundedCornerShape(11.dp),
                                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("space_export_scanned_pdf_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.PictureAsPdf,
                                                        contentDescription = null,
                                                        tint = palette.primary,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "تحويل الصور الممسوحة إلى PDF واحد ($previewDocCount)",
                                                        fontFamily = TajawalFontFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = palette.primary
                                                    )
                                                }
                                            }
                                        }

                                        if (spaceUiState.documents.isEmpty()) {
                                            EmptySpaceSectionCard(
                                                text = "لا توجد مستندات مشتركة مرفوعة في هذه المساحة بعد."
                                            )
                                        } else if (isPrivateDocsProtected && !isPrivateDocsUnlocked) {
                                            PrivateDocumentsLockedCard(
                                                documentCount = spaceUiState.documents.size,
                                                onUnlock = {
                                                    onVerifySensitiveAccess(
                                                        "فتح خزنة المستندات الخاصة",
                                                        "تحقق بالبصمة أو الوجه لعرض المستندات المرفوعة (${spaceUiState.documents.size})"
                                                    ) { }
                                                }
                                            )
                                        } else if (spaceUiState.filteredDocuments.isEmpty()) {
                                            EmptySpaceSectionCard(
                                                text = "لا توجد مستندات مطابقة للكلمات البحثية في النصوص أو العناوين."
                                            )
                                        } else {
                                            spaceUiState.filteredDocuments.forEach { doc ->
                                                val docAnnotationCount = spaceUiState.documentAnnotations.count {
                                                    it.documentId == doc.id
                                                }
                                                SpaceDocumentCard(
                                                    doc = doc,
                                                    annotationCount = docAnnotationCount,
                                                    matchedOcrSnippet = spaceUiState.docMatchedOcrSnippets[doc.id],
                                                    expiryCandidates = spaceUiState.docExpiryCandidates[doc.id].orEmpty(),
                                                    activeExpiryReminder = spaceUiState.expiryReminders.firstOrNull {
                                                        it.documentId == doc.id
                                                    },
                                                    currentUserId = currentUserId,
                                                    isBusy = spaceUiState.isBusy,
                                                    onPreview = {
                                                        onVerifySensitiveAccess(
                                                            "عرض مستند خاص",
                                                            "تحقق بالبصمة أو الوجه لفتح ${doc.title.ifBlank { doc.fileName }}"
                                                        ) {
                                                            spaceViewModel.recordDocumentViewed(doc)
                                                            spaceViewModel.selectDocumentForAi(doc.id)
                                                            previewDocument = doc
                                                        }
                                                    },
                                                    onOpenExpiryReminder = { expiryReminderDoc = doc },
                                                    onEditTags = { editingDocTags = doc },
                                                    onDelete = { spaceViewModel.deleteDocument(doc) }
                                                )
                                            }
                                        }
                                    }
                                }

                                SharedSpaceTab.ACTIVITY_LOG -> {
                                    SharedSpaceActivityLogSection(
                                        logs = spaceUiState.activityLogs,
                                        currentUserId = currentUserId,
                                        selectedFilter = activityFilter,
                                        searchQuery = activityQuery,
                                        onFilterChange = { activityFilter = it },
                                        onQueryChange = { activityQuery = it }
                                    )
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }

    if (homeUiState.isSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = contractsViewModel::closeForm,
            sheetState = sheetState,
            containerColor = palette.surface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            ContractFormContent(
                formState = homeUiState.formState,
                showCancelAlways = true,
                onTypeChange = contractsViewModel::updateFormType,
                onTitleChange = contractsViewModel::updateFormTitle,
                onPartyNameChange = contractsViewModel::updateFormPartyName,
                onPartyContactChange = contractsViewModel::updateFormPartyContact,
                onTermsChange = contractsViewModel::updateFormTerms,
                onDueDateChange = contractsViewModel::updateFormDueDate,
                onAmountChange = contractsViewModel::updateFormAmount,
                onRequireFreshApprovalChange = contractsViewModel::updateFormRequireFreshApproval,
                onCategorySelected = contractsViewModel::updateFormCategory,
                onTagsChanged = contractsViewModel::updateFormTags,
                onApplyExtractedMetadata = contractsViewModel::applyExtractedMetadata,
                onSubmit = { sendForApproval ->
                    contractsViewModel.submitForm(sendForApproval) { createdId ->
                        onOpenContractDetail(createdId)
                    }
                },
                onCancel = contractsViewModel::closeForm,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            )
        }
    }

    if (showPaymentMemoDialog && space != null) {
        CreatePaymentMemoDialog(
            space = space,
            currentUserId = currentUserId,
            isBusy = spaceUiState.isBusy,
            onCreate = { title, amount, payerUid, payerName, dueDate, note ->
                spaceViewModel.createPaymentMemo(
                    title = title,
                    amountText = amount,
                    payerUid = payerUid,
                    payerName = payerName,
                    dueDate = dueDate,
                    note = note,
                    linkedContractId = null,
                    onCreated = { showPaymentMemoDialog = false }
                )
            },
            onDismiss = { showPaymentMemoDialog = false }
        )
    }

    previewDocument?.let { doc ->
        val docAnnotations = remember(spaceUiState.documentAnnotations, doc.id) {
            spaceUiState.documentAnnotations.filter { it.documentId == doc.id }
        }
        val docCandidates = spaceUiState.docExpiryCandidates[doc.id].orEmpty()
        val docActiveReminder = spaceUiState.expiryReminders.firstOrNull { it.documentId == doc.id }
        DocumentAnnotationDialog(
            document = doc,
            annotations = docAnnotations,
            currentUserId = currentUserId,
            isBusy = spaceUiState.isBusy,
            aiState = spaceUiState.selectedDocAiState,
            expiryCandidates = docCandidates,
            activeExpiryReminder = docActiveReminder,
            onOpenExpiryReminder = { expiryReminderDoc = doc },
            onAnalyzeWithAi = { spaceViewModel.analyzeSpaceDocumentWithAi(doc) },
            onToggleObligation = { obligationId ->
                spaceViewModel.toggleDocObligationCompleted(doc.id, obligationId)
            },
            onAddAnnotation = { type, colorHex, xNorm, yNorm, widthNorm, heightNorm, text ->
                spaceViewModel.addDocumentAnnotation(
                    document = doc,
                    type = type,
                    colorHex = colorHex,
                    xNorm = xNorm,
                    yNorm = yNorm,
                    widthNorm = widthNorm,
                    heightNorm = heightNorm,
                    text = text
                )
            },
            onDeleteAnnotation = { annotation ->
                spaceViewModel.deleteDocumentAnnotation(annotation)
            },
            onDismiss = {
                previewDocument = null
                spaceViewModel.selectDocumentForAi(null)
            }
        )
    }

    expiryReminderDoc?.let { targetDoc ->
        val candidates = spaceUiState.docExpiryCandidates[targetDoc.id].orEmpty()
        val existing = spaceUiState.expiryReminders.firstOrNull { it.documentId == targetDoc.id }
        ExpiryReminderDialog(
            documentName = targetDoc.title.ifBlank { targetDoc.fileName },
            candidates = candidates,
            existingReminder = existing,
            onDismiss = { expiryReminderDoc = null },
            onConfirm = { expiryDateIso, leadDays, sourceSnippet ->
                expiryReminderDoc = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !ReminderHelper.hasNotificationPermission(context)
                ) {
                    pendingSpaceExpirySave = PendingSpaceExpirySave(
                        doc = targetDoc,
                        expiryDateIso = expiryDateIso,
                        leadDays = leadDays,
                        sourceSnippet = sourceSnippet
                    )
                    spaceNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    spaceViewModel.saveDocumentExpiryReminder(
                        context = context,
                        doc = targetDoc,
                        expiryDateIso = expiryDateIso,
                        leadDays = leadDays,
                        sourceSnippet = sourceSnippet
                    )
                }
            },
            onDelete = { reminderId ->
                expiryReminderDoc = null
                spaceViewModel.deleteDocumentExpiryReminder(context, reminderId)
            }
        )
    }

    readySpacePdfFile?.let { pdfReady ->
        AlertDialog(
            onDismissRequest = { readySpacePdfFile = null },
            containerColor = palette.surface,
            modifier = Modifier.testTag("space_scanned_pdf_dialog"),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = palette.primary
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
                        text = "تم تحويل المستندات الممسوحة إلى ملف PDF واحد بمقاس A4 لسهولة المشاركة والأرشفة والطباعة.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp,
                        color = InkMuted
                    )
                    Button(
                        onClick = {
                            readySpacePdfFile = null
                            CryptoAndPdfUtils.printPdfDocument(
                                context = context,
                                pdfFile = pdfReady,
                                jobName = "اتفقنا - ${space?.title ?: "مستندات المساحة"}"
                            )
                        },
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("space_print_scanned_pdf_button")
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
                            readySpacePdfFile = null
                            val pdfUri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                pdfReady
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, pdfUri)
                                putExtra(Intent.EXTRA_SUBJECT, space?.title ?: "مستندات المساحة المشتركة")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "مشاركة / حفظ ملف PDF الموحد")
                            )
                        },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("space_share_scanned_pdf_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "مشاركة / حفظ ملف PDF",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = palette.primary
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { readySpacePdfFile = null }) {
                    Text("إغلاق", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        )
    }

    if (showDocumentScanner) {
        DocumentScannerDialog(
            initialTitle = docTitleInput.trim(),
            initialImageUri = scannerInitialUri,
            saveButtonLabel = "قص وتحسين وحفظ في المساحة المشتركة",
            onDismiss = {
                showDocumentScanner = false
                scannerInitialUri = null
            },
            onMultiPagePdfScanned = { scannedTitle, processedPdf, pdfFile ->
                val cat = docUploadCategory
                val tags = docUploadTags
                showDocumentScanner = false
                scannerInitialUri = null
                docTitleInput = ""
                docUploadTags = emptyList()
                spaceViewModel.addGeneratedPdfDocument(scannedTitle, processedPdf, pdfFile, category = cat, tags = tags)
                readySpacePdfFile = pdfFile
            },
            onDocumentScanned = { scannedTitle, processed ->
                val cat = docUploadCategory
                val tags = docUploadTags
                showDocumentScanner = false
                scannerInitialUri = null
                docTitleInput = ""
                docUploadTags = emptyList()
                spaceViewModel.addScannedDocument(scannedTitle, processed, category = cat, tags = tags)
            }
        )
    }

    editingDocTags?.let { targetDoc ->
        DocumentTagEditorDialog(
            documentTitle = targetDoc.title.ifBlank { targetDoc.fileName },
            initialCategory = targetDoc.effectiveCategoryEnum,
            initialTags = targetDoc.tags,
            isBusy = spaceUiState.isBusy,
            onDismiss = { editingDocTags = null },
            onSave = { cat, tags ->
                editingDocTags = null
                spaceViewModel.updateDocumentCategorization(targetDoc, cat, tags)
            }
        )
    }
}

@Composable
private fun EmptySpaceSectionCard(text: String) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            fontFamily = TajawalFontFamily,
            fontSize = 13.sp,
            color = InkMuted,
            modifier = Modifier.padding(18.dp)
        )
    }
}

@Composable
private fun PrivateDocumentsLockedCard(
    documentCount: Int,
    onUnlock: () -> Unit
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.primaryTint
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = palette.primaryDark,
                    modifier = Modifier
                        .padding(12.dp)
                        .size(26.dp)
                )
            }
            Text(
                text = "خزنة المستندات الخاصة محمية بالبصمة",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = InkPrimary
            )
            Text(
                text = "توجد ($documentCount) مستندات وصور مشفرة في هذه المساحة. أكد هويتك بالبصمة أو الوجه لعرضها.",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted
            )
            Button(
                onClick = onUnlock,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("unlock_private_docs_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "فتح المستندات بالبصمة / الوجه",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun PaymentReminderMonitorCard(
    contracts: List<ContractRecord>,
    reminders: List<SpacePaymentReminder>,
    isBusy: Boolean,
    onSendContractReminder: (ContractRecord) -> Unit
) {
    val palette = LocalAppPalette.current
    val dueContracts = remember(contracts) {
        contracts.filter {
            it.statusEnum != ContractStatus.COMPLETED && !it.dueDate.isNullOrBlank()
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_reminder_monitor_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = palette.secondaryFg,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مراقب مواعيد الدفع والتذكيرات",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = InkPrimary
                    )
                    Text(
                        text = "يراقب مواعيد العقود تلقائيًا ويرسل إشعارًا محليًا للطرفين",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkMuted
                    )
                }
            }

            if (dueContracts.isEmpty()) {
                Text(
                    text = "لا توجد عقود نشطة بموعد استحقاق محدد حاليًا.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted
                )
            } else {
                dueContracts.forEach { contract ->
                    val due = contract.dueDate.orEmpty()
                    val (badgeLabel, urgency) = AgreementFormatters.formatDueBadge(due, false)
                    val dueTint = when (urgency) {
                        DueUrgency.OVERDUE -> OverdueColor
                        DueUrgency.DUE_SOON -> DueSoonColor
                        DueUrgency.NORMAL -> palette.primaryDark
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.softSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = contract.title,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "الموعد: $badgeLabel ($due)",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = dueTint,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OutlinedButton(
                                onClick = { onSendContractReminder(contract) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("space_remind_contract_${contract.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "تذكير للطرفين",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = palette.primary
                                )
                            }
                        }
                    }
                }
            }

            if (reminders.isNotEmpty()) {
                Text(
                    text = "أحدث إشعارات السداد المرسلة للطرفين (${reminders.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = InkMuted
                )
                reminders.take(3).forEach { rem ->
                    Text(
                        text = "• ${rem.contractTitle}: ${rem.message} (بواسطة ${rem.triggeredByName})",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkDetails,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PaymentMemoCard(
    memo: PaymentMemo,
    currentUserId: String,
    isBusy: Boolean,
    onMarkPaid: () -> Unit,
    onSendReminder: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalAppPalette.current
    val status = memo.statusEnum
    val isPaid = status == PaymentMemoStatus.PAID
    val canDelete = !isPaid && memo.createdByUid == currentUserId

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, if (isPaid) palette.primary.copy(alpha = 0.25f) else palette.cardBorder),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_memo_${memo.id}")
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = memo.title,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = status.badgeBg
                ) {
                    Text(
                        text = status.displayLabel,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = status.badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.secondaryTint
                ) {
                    Text(
                        text = "${AgreementFormatters.formatAmount(memo.amount)} ${memo.currency}",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = palette.secondaryFg,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "المُكلّف بالسداد: ${memo.payerName}",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkDetails
                )
            }

            memo.dueDate?.takeIf { it.isNotBlank() }?.let { due ->
                Text(
                    text = "موعد السداد: ${AgreementFormatters.formatDate(due).ifBlank { due }}",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted
                )
            }

            memo.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkDetails
                )
            }

            if (!isPaid || canDelete) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isPaid) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onMarkPaid,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primary,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("mark_memo_paid_${memo.id}")
                            ) {
                                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "تأكيد السداد",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            OutlinedButton(
                                onClick = onSendReminder,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("remind_memo_${memo.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "تذكير",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = palette.primary
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (canDelete) {
                        IconButton(onClick = onDelete, enabled = !isBusy) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "حذف المذكرة",
                                tint = OverdueColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpaceDocumentCard(
    doc: SpaceDocument,
    annotationCount: Int,
    matchedOcrSnippet: String? = null,
    expiryCandidates: List<ExtractedExpiryDateCandidate> = emptyList(),
    activeExpiryReminder: ContractExpiryReminder? = null,
    currentUserId: String,
    isBusy: Boolean,
    onPreview: () -> Unit,
    onOpenExpiryReminder: () -> Unit = {},
    onEditTags: () -> Unit = {},
    onDelete: () -> Unit
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPreview)
            .testTag("space_document_${doc.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.tertiaryTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (doc.mimeType.contains("pdf")) Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,
                        contentDescription = null,
                        tint = palette.tertiaryFg,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title.ifBlank { doc.fileName },
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "بواسطة ${doc.uploadedByName} · ${(doc.sizeBytes / 1024).coerceAtLeast(1)} KB",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkMuted
                    )
                    Text(
                        text = "SHA-256: ${doc.sha256Hash.take(22)}...",
                        fontFamily = DmSansFontFamily,
                        fontSize = 10.sp,
                        color = InkMuted
                    )
                }
                if (doc.uploadedByUid == currentUserId) {
                    IconButton(
                        onClick = onDelete,
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_space_doc_${doc.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "حذف المستند",
                            tint = OverdueColor
                        )
                    }
                }
            }

            DocumentCategoryAndTagsRow(
                category = doc.effectiveCategoryEnum,
                tags = doc.tags,
                maxTags = 3,
                onEditClick = onEditTags,
                editTestTag = "edit_space_doc_tags_${doc.id}"
            )

            if (!matchedOcrSnippet.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primaryTint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("space_doc_ocr_match_${doc.id}")
                ) {
                    Text(
                        text = "تطابق النص: $matchedOcrSnippet",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = palette.primaryDark,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            if (expiryCandidates.isNotEmpty() || activeExpiryReminder != null) {
                val reminderLabel = if (activeExpiryReminder != null) {
                    "تذكير انتهاء مفعّل: ${activeExpiryReminder.expiryDateIso} (قبل ${activeExpiryReminder.leadDays} يوم) ✓"
                } else {
                    "تاريخ انتهاء مرصود (${expiryCandidates.first().isoDate}) · اضغط لتعيين تذكير"
                }
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (activeExpiryReminder != null) palette.primaryTint else NoticeAmberBg,
                    border = BorderStroke(
                        1.dp,
                        if (activeExpiryReminder != null) palette.primary.copy(alpha = 0.35f) else NoticeAmberBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { onOpenExpiryReminder() }
                        .testTag("space_doc_expiry_reminder_${doc.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (activeExpiryReminder != null) {
                                Icons.Rounded.NotificationsActive
                            } else {
                                Icons.Rounded.AlarmAdd
                            },
                            contentDescription = "تذكير انتهاء العقد",
                            tint = if (activeExpiryReminder != null) palette.primaryDark else NoticeAmberText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = reminderLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (activeExpiryReminder != null) palette.primaryDark else NoticeAmberText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = palette.primaryTint
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BorderColor,
                            contentDescription = null,
                            tint = palette.primaryDark,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (!doc.extractedText.isNullOrBlank()) {
                                "عرض · OCR · ملاحظات · تلخيص AI"
                            } else {
                                "عرض · ملاحظات وتظليل وختم"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.primaryDark
                        )
                    }
                }

                if (annotationCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = palette.secondaryTint
                    ) {
                        Text(
                            text = "$annotationCount تعليق/ختم",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.secondaryFg,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharedSpaceActivityLogSection(
    logs: List<SpaceActivityLog>,
    currentUserId: String,
    selectedFilter: SpaceActivityFilter,
    searchQuery: String,
    onFilterChange: (SpaceActivityFilter) -> Unit,
    onQueryChange: (String) -> Unit
) {
    val palette = LocalAppPalette.current
    val timeFormatter = remember {
        SimpleDateFormat("d MMM yyyy · hh:mm:ss a", Locale.forLanguageTag("ar-EG"))
    }
    val filteredLogs = remember(logs, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        logs.filter { log ->
            val ev = log.eventTypeEnum
            val matchesCategory = selectedFilter.categoryKey == null || ev.category == selectedFilter.categoryKey
            val matchesQuery = q.isEmpty() || listOfNotNull(
                log.actorName,
                log.summary,
                log.targetTitle,
                ev.displayLabel,
                log.deviceInfo
            ).joinToString(" ").lowercase().contains(q)
            matchesCategory && matchesQuery
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Immutable Audit Shield Banner
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.primaryTint.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("space_activity_immutable_banner")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = palette.primaryDark,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "سجل نشاط ثابت وغير قابل للتعديل",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = palette.primaryDark
                    )
                    Text(
                        text = "يوثّق كل رفع مستند، مشاهدة، توقيع، ملاحظة أو تذكير دفع بطابع زمني موثّق لضمان الشفافية الكاملة بين الطرفين.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkDetails,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        if (logs.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = "ابحث في السجل باسم الطرف أو الحدث أو المستند...",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkPlaceholder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "بحث في سجل النشاط",
                        tint = palette.primary,
                        modifier = Modifier.size(19.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("space_activity_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "مسح البحث",
                                tint = InkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(11.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.surface,
                    unfocusedContainerColor = palette.surface,
                    focusedBorderColor = palette.primary,
                    unfocusedBorderColor = palette.cardBorder,
                    focusedTextColor = InkPrimary,
                    unfocusedTextColor = InkPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("space_activity_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpaceActivityFilter.entries.forEach { filter ->
                    val selected = filter == selectedFilter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterChange(filter) },
                        label = {
                            Text(
                                text = filter.label,
                                fontFamily = TajawalFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryTint,
                            selectedLabelColor = palette.primaryDark,
                            containerColor = palette.surface,
                            labelColor = InkMuted
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("space_activity_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (logs.isEmpty()) {
            EmptySpaceSectionCard(
                text = "سيتم تسجيل جميع الأحداث والمشاهدات والتوقيعات في هذه المساحة تلقائيًا هنا."
            )
        } else if (filteredLogs.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, BorderLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "لا توجد أحداث مطابقة للتصفية أو البحث الحالي.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp,
                        color = InkMuted
                    )
                    TextButton(
                        onClick = {
                            onFilterChange(SpaceActivityFilter.ALL)
                            onQueryChange("")
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "عرض كل السجل",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryDark
                        )
                    }
                }
            }
        } else {
            filteredLogs.forEach { log ->
                SpaceActivityLogCard(
                    log = log,
                    currentUserId = currentUserId,
                    timeFormatter = timeFormatter
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceActivityLogCard(
    log: SpaceActivityLog,
    currentUserId: String,
    timeFormatter: SimpleDateFormat
) {
    val palette = LocalAppPalette.current
    val eventType = log.eventTypeEnum
    val icon = when (eventType) {
        SpaceActivityEventType.SPACE_CREATED,
        SpaceActivityEventType.CONTRACT_CREATED,
        SpaceActivityEventType.PARTY_JOINED -> Icons.Rounded.VerifiedUser
        SpaceActivityEventType.SIGNATURE_ADDED -> Icons.Rounded.Draw
        SpaceActivityEventType.SPACE_VIEWED,
        SpaceActivityEventType.DOCUMENT_VIEWED -> Icons.Rounded.Visibility
        SpaceActivityEventType.DOCUMENT_ANNOTATED -> Icons.Rounded.BorderColor
        SpaceActivityEventType.DOCUMENT_UPLOADED -> Icons.Rounded.FolderShared
        SpaceActivityEventType.DOCUMENT_DELETED -> Icons.Outlined.DeleteOutline
        SpaceActivityEventType.PAYMENT_MEMO_ADDED,
        SpaceActivityEventType.PAYMENT_MEMO_PAID,
        SpaceActivityEventType.REMINDER_SENT -> Icons.Rounded.Payments
    }
    val (badgeBg, badgeFg) = when (eventType.category) {
        "SIGNATURES" -> palette.primaryTint to palette.primaryDark
        "PAYMENTS" -> palette.secondaryTint to palette.secondaryFg
        "DOCUMENTS" -> palette.tertiaryTint to palette.tertiaryFg
        "VIEWS" -> palette.softSurface to InkDetails
        else -> palette.primaryTint to palette.primaryDark
    }
    val timestampText = log.createdAt?.toDate()?.let { timeFormatter.format(it) } ?: "الآن (طابع الخادم)"
    val isMe = log.actorUid == currentUserId

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("space_activity_item_${log.id}")
    ) {
        Row(
            modifier = Modifier.padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                        Text(
                            text = eventType.displayLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = palette.softSurface) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = InkMuted,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "سجل ثابت",
                                fontFamily = TajawalFontFamily,
                                fontSize = 10.sp,
                                color = InkMuted
                            )
                        }
                    }
                }

                Text(
                    text = log.summary,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )

                Text(
                    text = "بواسطة: ${log.actorName}${if (isMe) " (أنت)" else ""}",
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkDetails
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = InkMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = timestampText,
                            fontFamily = DmSansFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }

                    if (log.deviceInfo.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = InkMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = log.deviceInfo.take(24),
                                fontFamily = DmSansFontFamily,
                                fontSize = 10.sp,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePaymentMemoDialog(
    space: SharedSpace,
    currentUserId: String,
    isBusy: Boolean,
    onCreate: (title: String, amount: String, payerUid: String, payerName: String, dueDate: String?, note: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val partnerUid = space.partnerUidFor(currentUserId) ?: currentUserId
    val partnerName = space.partnerNameFor(currentUserId).ifBlank { "الطرف الآخر" }
    val myName = space.myNameFor(currentUserId).ifBlank { "أنا" }

    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var payerIsPartner by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "مذكرة دفع جديدة",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = InkPrimary
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("عنوان الدفعة / القسط", fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                    placeholder = { Text("مثال: القسط الأول من السلفة", fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("memo_title_input")
                )

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("المبلغ (جنيه)", fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                    placeholder = { Text("1500", fontFamily = DmSansFontFamily, fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("memo_amount_input")
                )

                Text(
                    text = "مَن يدفع هذا المبلغ؟",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = InkPrimary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = payerIsPartner,
                        onClick = { payerIsPartner = true },
                        label = { Text(partnerName, fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryTint,
                            selectedLabelColor = palette.primaryDark
                        )
                    )
                    FilterChip(
                        selected = !payerIsPartner,
                        onClick = { payerIsPartner = false },
                        label = { Text(myName, fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primaryTint,
                            selectedLabelColor = palette.primaryDark
                        )
                    )
                }

                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text("تاريخ الاستحقاق YYYY-MM-DD (اختياري)", fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                    placeholder = { Text("2026-12-15", fontFamily = DmSansFontFamily, fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("ملاحظة (اختياري)", fontFamily = TajawalFontFamily, fontSize = 12.sp) },
                    maxLines = 3,
                    shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                    }
                    Button(
                        onClick = {
                            onCreate(
                                title,
                                amount,
                                if (payerIsPartner) partnerUid else currentUserId,
                                if (payerIsPartner) partnerName else myName,
                                dueDate.ifBlank { null },
                                note.ifBlank { null }
                            )
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("memo_submit_button")
                    ) {
                        Text("حفظ المذكرة", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
