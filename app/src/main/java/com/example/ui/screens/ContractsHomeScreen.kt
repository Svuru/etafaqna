package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ContractRecord
import com.example.data.DocumentCategory
import com.example.data.InviteLookup
import com.example.data.SharedSpace
import com.example.ui.ContractFilter
import com.example.ui.ContractsHomeUiState
import com.example.ui.ContractsViewModel
import com.example.ui.SharedSpaceFilter
import com.example.ui.components.AnimatedThemeBackground
import com.example.ui.components.BrandLogo
import com.example.ui.components.CategorizedDocumentsQuickSection
import com.example.ui.components.ContractCard
import com.example.ui.components.ContractFormContent
import com.example.ui.components.DocumentCategoryFilterBar
import com.example.ui.components.HeroSection
import com.example.ui.components.JoinContractDialog
import com.example.ui.components.OfflineCacheBanner
import com.example.ui.components.StatsRow
import com.example.ui.components.TopBar
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import com.example.ui.components.UpcomingExpiryRemindersHomeCard
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DashedBorder
import com.example.ui.theme.HeartCoral
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.ToastDarkBg
import com.example.util.AgreementFormatters
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ContractsHomeScreen(
    currentUserId: String,
    uiState: ContractsHomeUiState,
    viewModel: ContractsViewModel,
    remindersEnabled: Boolean,
    defaultRequireFreshApproval: Boolean,
    showBiometricLockAction: Boolean = false,
    isSharedSpacesProtected: Boolean = false,
    onLockVault: () -> Unit = {},
    onRequestReminders: () -> Unit,
    onOpenContractDetail: (String) -> Unit,
    onOpenSharedSpace: (String) -> Unit,
    onOpenSecurityCenter: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenAuthenticityChecker: () -> Unit = {},
    onOpenIdentityVerification: () -> Unit,
    onOpenSettings: () -> Unit,
    onThemes: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    LaunchedEffect(uiState.incomingInvites) {
        if (uiState.incomingInvites.isNotEmpty()) {
            viewModel.checkIncomingInviteNotifications(context)
        }
    }

    AnimatedThemeBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val availableWidth = maxWidth
            val isTwoPane = availableWidth >= 820.dp
            val isCompact = availableWidth < 600.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    Box(Modifier.fillMaxWidth().windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    ), contentAlignment = Alignment.Center) {
                        Box(Modifier.widthIn(max = 1140.dp).fillMaxWidth()
                            .padding(horizontal = if (isCompact) 16.dp else 28.dp)) {
                            com.example.ui.components.BrandHeader(onThemes, onOpenSettings)
                        }
                    }
                },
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
                floatingActionButton = {
                    if (!isTwoPane) {
                        FloatingActionButton(
                            onClick = {
                                viewModel.openNewForm(
                                    openSheet = true,
                                    defaultRequireFreshApproval = defaultRequireFreshApproval
                                )
                            },
                            containerColor = palette.primary,
                            contentColor = Color.White,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("fab_new_contract")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.hero_cta)
                            )
                        }
                    }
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
                            .widthIn(max = 1140.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = if (isCompact) 16.dp else 28.dp,
                            vertical = 4.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            TopBar(
                                showSyncLabel = !isCompact || availableWidth >= 420.dp,
                                isIdVerified = uiState.userProfile?.isIdVerified == true,
                                remindersEnabled = remindersEnabled,
                                showBiometricLockAction = showBiometricLockAction,
                                onLockVaultClick = onLockVault,
                                onReminderClick = onRequestReminders,
                                onSecurityCenterClick = onOpenSecurityCenter,
                                onIdentityVerificationClick = onOpenIdentityVerification,
                                onSignOutClick = onSignOut
                            )
                        }

                        if (uiState.isOfflineMode) {
                            item {
                                OfflineCacheBanner(visible = true)
                            }
                        }

                        if (uiState.incomingInvites.isNotEmpty()) {
                            item {
                                AnimatedVisibility(
                                    visible = uiState.incomingInvites.isNotEmpty(),
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    IncomingInvitesBanner(
                                        invites = uiState.incomingInvites,
                                        isJoining = uiState.isJoining,
                                        onAcceptInvite = { invite ->
                                            viewModel.joinByInviteCodeDirect(
                                                rawCode = invite.inviteCode,
                                                onJoined = onOpenContractDetail
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        item {
                            HeroSection(
                                onNewAgreementClick = {
                                    viewModel.openNewForm(
                                        openSheet = !isTwoPane,
                                        defaultRequireFreshApproval = defaultRequireFreshApproval
                                    )
                                }
                            )
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::openJoinDialog,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("join_by_code_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Key,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.join_contract_cta),
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = palette.primary
                                    )
                                }

                                OutlinedButton(
                                    onClick = onOpenQrScanner,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("hero_scan_qr_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.QrCodeScanner,
                                        contentDescription = "مسح QR",
                                        tint = palette.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.qr_scan_button),
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = palette.primary
                                    )
                                }

                                OutlinedButton(
                                    onClick = onOpenSecurityCenter,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, palette.cardBorder),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("hero_security_center_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = "مركز الأمان",
                                        tint = palette.primaryDark,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.secure_id_brand_title),
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = InkPrimary
                                    )
                                }

                                OutlinedButton(
                                    onClick = onOpenAuthenticityChecker,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, palette.cardBorder),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("hero_authenticity_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = "التحقق من وثوقية اتفاق",
                                        tint = InkMuted,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "وثوقية اتفاق",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = InkPrimary
                                    )
                                }
                            }
                        }

                        item {
                            StatsRow(
                                totalCount = uiState.allCount,
                                upcomingCount = uiState.upcomingCount,
                                completedCount = uiState.completedCount,
                                compact = isCompact
                            )
                        }

                        if (uiState.upcomingExpiryReminders.isNotEmpty()) {
                            item {
                                UpcomingExpiryRemindersHomeCard(
                                    reminders = uiState.upcomingExpiryReminders,
                                    onReminderClick = { reminder ->
                                        when {
                                            !reminder.contractId.isNullOrBlank() ->
                                                onOpenContractDetail(reminder.contractId)
                                            !reminder.spaceId.isNullOrBlank() ->
                                                onOpenSharedSpace(reminder.spaceId)
                                        }
                                    }
                                )
                            }
                        }

                        if (uiState.hasAnySpaces) {
                            item {
                                SharedSpacesStrip(
                                    currentUserId = currentUserId,
                                    spaces = uiState.filteredSpaces,
                                    totalSpacesCount = uiState.spaces.size,
                                    contracts = uiState.allContracts,
                                    searchQuery = uiState.spaceSearchQuery,
                                    activeFilter = uiState.spaceFilter,
                                    selectedDate = uiState.spaceSelectedDate,
                                    matchedContractHint = uiState.spaceMatchedContractHint,
                                    matchedDocumentHint = uiState.spaceMatchedDocumentHint,
                                    isSharedSpacesProtected = isSharedSpacesProtected,
                                    onSearchChange = viewModel::onSpaceSearchQueryChange,
                                    onFilterSelected = viewModel::onSpaceFilterSelected,
                                    onDateSelected = viewModel::onSpaceDateSelected,
                                    onClearFilters = viewModel::clearSpaceFilters,
                                    onOpenSharedSpace = onOpenSharedSpace
                                )
                            }
                        }

                        if (isTwoPane) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1.32f),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        WorkspaceHeader(
                                            filteredCount = uiState.filteredContracts.size,
                                            searchQuery = uiState.searchQuery,
                                            activeFilter = uiState.filter,
                                            selectedCategory = uiState.selectedCategory,
                                            categoryCounts = uiState.categoryCounts,
                                            totalCategorizedCount = uiState.totalCategorizedCount,
                                            availableTags = uiState.availableTags,
                                            selectedTag = uiState.selectedTag,
                                            compact = false,
                                            onSearchChange = viewModel::onSearchQueryChange,
                                            onFilterSelected = viewModel::onFilterSelected,
                                            onCategorySelected = viewModel::onCategorySelected,
                                            onTagSelected = viewModel::onTagSelected
                                        )

                                        if (uiState.categorizedDocuments.isNotEmpty()) {
                                            CategorizedDocumentsQuickSection(
                                                documents = uiState.categorizedDocuments,
                                                selectedCategory = uiState.selectedCategory,
                                                selectedTag = uiState.selectedTag,
                                                onOpenSpace = onOpenSharedSpace,
                                                onOpenContract = onOpenContractDetail,
                                                onClearCategoryFilter = viewModel::clearCategoryFilters
                                            )
                                        }

                                        ContractsListSection(
                                            currentUserId = currentUserId,
                                            uiState = uiState,
                                            onNewContractClick = {
                                                viewModel.openNewForm(
                                                    openSheet = false,
                                                    defaultRequireFreshApproval = defaultRequireFreshApproval
                                                )
                                            },
                                            onJoinByCodeClick = viewModel::openJoinDialog,
                                            onOpenDetail = onOpenContractDetail,
                                            onShareInvite = { shareInvite(context, it) },
                                            onEditDraft = { viewModel.openEditForm(it, openSheet = false) },
                                            onDeleteDraft = viewModel::requestDeleteDraft
                                        )
                                    }

                                    Surface(
                                        modifier = Modifier.weight(0.95f),
                                        shape = RoundedCornerShape(18.dp),
                                        color = palette.surface.copy(alpha = 0.96f),
                                        border = BorderStroke(1.dp, palette.cardBorder),
                                        shadowElevation = 2.dp
                                    ) {
                                        ContractFormContent(
                                            formState = uiState.formState,
                                            showCancelAlways = false,
                                            onTypeChange = viewModel::updateFormType,
                                            onTitleChange = viewModel::updateFormTitle,
                                            onPartyNameChange = viewModel::updateFormPartyName,
                                            onPartyContactChange = viewModel::updateFormPartyContact,
                                            onTermsChange = viewModel::updateFormTerms,
                                            onDueDateChange = viewModel::updateFormDueDate,
                                            onAmountChange = viewModel::updateFormAmount,
                                            onRequireFreshApprovalChange = viewModel::updateFormRequireFreshApproval,
                                            onCategorySelected = viewModel::updateFormCategory,
                                            onTagsChanged = viewModel::updateFormTags,
                                            onApplyExtractedMetadata = viewModel::applyExtractedMetadata,
                                            onSubmit = { sendForApproval ->
                                                viewModel.submitForm(sendForApproval) { createdId ->
                                                    onOpenContractDetail(createdId)
                                                }
                                            },
                                            onCancel = viewModel::cancelEditInline,
                                            modifier = Modifier.padding(22.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            item {
                                WorkspaceHeader(
                                    filteredCount = uiState.filteredContracts.size,
                                    searchQuery = uiState.searchQuery,
                                    activeFilter = uiState.filter,
                                    selectedCategory = uiState.selectedCategory,
                                    categoryCounts = uiState.categoryCounts,
                                    totalCategorizedCount = uiState.totalCategorizedCount,
                                    availableTags = uiState.availableTags,
                                    selectedTag = uiState.selectedTag,
                                    compact = isCompact,
                                    onSearchChange = viewModel::onSearchQueryChange,
                                    onFilterSelected = viewModel::onFilterSelected,
                                    onCategorySelected = viewModel::onCategorySelected,
                                    onTagSelected = viewModel::onTagSelected
                                )
                            }

                            if (uiState.categorizedDocuments.isNotEmpty()) {
                                item {
                                    CategorizedDocumentsQuickSection(
                                        documents = uiState.categorizedDocuments,
                                        selectedCategory = uiState.selectedCategory,
                                        selectedTag = uiState.selectedTag,
                                        onOpenSpace = onOpenSharedSpace,
                                        onOpenContract = onOpenContractDetail,
                                        onClearCategoryFilter = viewModel::clearCategoryFilters
                                    )
                                }
                            }

                            if (uiState.isLoading) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = palette.primary)
                                    }
                                }
                            } else if (!uiState.loadError.isNullOrBlank()) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = palette.surface,
                                        border = BorderStroke(1.dp, OverdueColor.copy(alpha = 0.3f))
                                    ) {
                                        Text(
                                            text = uiState.loadError,
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 13.sp,
                                            color = OverdueColor,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            } else if (!uiState.hasAnyContracts) {
                                item {
                                    EmptyContractsCard(
                                        onNewContractClick = {
                                            viewModel.openNewForm(
                                                openSheet = true,
                                                defaultRequireFreshApproval = defaultRequireFreshApproval
                                            )
                                        },
                                        onJoinClick = viewModel::openJoinDialog
                                    )
                                }
                            } else if (uiState.filteredContracts.isEmpty()) {
                                item { NoResultsCard() }
                            } else {
                                items(
                                    items = uiState.filteredContracts,
                                    key = { it.id }
                                ) { contract ->
                                    ContractCard(
                                        contract = contract,
                                        currentUserId = currentUserId,
                                        matchedOcrHint = uiState.contractMatchedOcrHint[contract.id],
                                        onOpenDetail = { onOpenContractDetail(contract.id) },
                                        onShareInvite = { shareInvite(context, contract) },
                                        onEditDraft = { viewModel.openEditForm(contract, openSheet = true) },
                                        onDeleteDraft = { viewModel.requestDeleteDraft(contract) },
                                        modifier = if (animationsEnabled) Modifier.animateItem() else Modifier
                                    )
                                }
                            }
                        }

                        item { DisclaimerBanner() }

                        item {
                            AppFooter(onOpenIdentityVerification = onOpenIdentityVerification)
                            Spacer(modifier = Modifier.height(72.dp))
                        }
                    }
                }
            }

            if (!isTwoPane && uiState.isSheetOpen) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = viewModel::closeForm,
                    sheetState = sheetState,
                    containerColor = palette.surface,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                ) {
                    ContractFormContent(
                        formState = uiState.formState,
                        showCancelAlways = true,
                        onTypeChange = viewModel::updateFormType,
                        onTitleChange = viewModel::updateFormTitle,
                        onPartyNameChange = viewModel::updateFormPartyName,
                        onPartyContactChange = viewModel::updateFormPartyContact,
                        onTermsChange = viewModel::updateFormTerms,
                        onDueDateChange = viewModel::updateFormDueDate,
                        onAmountChange = viewModel::updateFormAmount,
                        onRequireFreshApprovalChange = viewModel::updateFormRequireFreshApproval,
                        onCategorySelected = viewModel::updateFormCategory,
                        onTagsChanged = viewModel::updateFormTags,
                        onApplyExtractedMetadata = viewModel::applyExtractedMetadata,
                        onSubmit = { sendForApproval ->
                            viewModel.submitForm(sendForApproval) { createdId ->
                                onOpenContractDetail(createdId)
                            }
                        },
                        onCancel = viewModel::closeForm,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 28.dp)
                    )
                }
            }
        }
    }

    if (uiState.isJoinDialogOpen) {
        JoinContractDialog(
            inviteCode = uiState.joinCodeInput,
            errorMessage = uiState.joinError,
            isJoining = uiState.isJoining,
            onCodeChange = viewModel::updateJoinCode,
            onConfirm = { viewModel.submitJoinByCode(onJoined = onOpenContractDetail) },
            onOpenQrScanner = {
                viewModel.dismissJoinDialog()
                onOpenQrScanner()
            },
            onDismiss = viewModel::dismissJoinDialog
        )
    }

    uiState.pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDraft,
            containerColor = palette.surface,
            title = {
                Text(
                    text = stringResource(R.string.delete_dialog_title),
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
            },
            text = {
                Text(
                    text = "متأكد إنك عايز تحذف مسودة «${target.title}»؟",
                    fontFamily = TajawalFontFamily,
                    color = InkMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDeleteDraft,
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.delete_dialog_confirm),
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = OverdueColor
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissDeleteDraft,
                    modifier = Modifier.testTag("cancel_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.delete_dialog_cancel),
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        )
    }
}

@Composable
private fun WorkspaceHeader(
    filteredCount: Int,
    searchQuery: String,
    activeFilter: ContractFilter,
    selectedCategory: DocumentCategory?,
    categoryCounts: Map<DocumentCategory, Int>,
    totalCategorizedCount: Int,
    availableTags: List<String>,
    selectedTag: String?,
    compact: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelected: (ContractFilter) -> Unit,
    onCategorySelected: (DocumentCategory?) -> Unit,
    onTagSelected: (String?) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = stringResource(R.string.section_eyebrow),
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkSubtle
                )
                Text(
                    text = stringResource(R.string.section_title),
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 22.sp else 25.sp,
                    color = InkPrimary
                )
            }
            Text(
                text = if (filteredCount == 1) "1 مستند" else "$filteredCount مستندات",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted,
                modifier = Modifier.testTag("list_count")
            )
        }

        SearchBox(
            query = searchQuery,
            onQueryChange = onSearchChange,
            modifier = Modifier.fillMaxWidth()
        )
        FilterTabs(
            activeFilter = activeFilter,
            onFilterSelected = onFilterSelected,
            modifier = Modifier.fillMaxWidth()
        )
        DocumentCategoryFilterBar(
            selectedCategory = selectedCategory,
            categoryCounts = categoryCounts,
            availableTags = availableTags,
            selectedTag = selectedTag,
            onCategorySelected = onCategorySelected,
            onTagSelected = onTagSelected,
            totalCount = totalCategorizedCount,
            testTagPrefix = "home_category_filter"
        )
    }
}

@Composable
private fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = stringResource(R.string.search_placeholder),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkPlaceholder
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.search_cd),
                tint = Color(0xFF8F9388),
                modifier = Modifier.size(20.dp)
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(11.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = palette.surface,
            unfocusedContainerColor = palette.surface,
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = BorderLine,
            focusedTextColor = InkPrimary,
            unfocusedTextColor = InkPrimary
        ),
        modifier = modifier.testTag("search_input")
    )
}

@Composable
private fun FilterTabs(
    activeFilter: ContractFilter,
    onFilterSelected: (ContractFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.filterTrack)
            .horizontalScroll(rememberScrollState())
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val tabs = listOf(
            ContractFilter.ALL to stringResource(R.string.filter_all),
            ContractFilter.DRAFT to stringResource(R.string.filter_draft),
            ContractFilter.PENDING_APPROVALS to stringResource(R.string.filter_pending),
            ContractFilter.SIGNED to stringResource(R.string.filter_signed),
            ContractFilter.COMPLETED to stringResource(R.string.filter_completed)
        )
        tabs.forEach { (filter, label) ->
            val selected = filter == activeFilter
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) palette.surface else Color.Transparent)
                    .clickable { onFilterSelected(filter) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("filter_${filter.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = TajawalFontFamily,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (selected) palette.primaryDark else InkMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ContractsListSection(
    currentUserId: String,
    uiState: ContractsHomeUiState,
    onNewContractClick: () -> Unit,
    onJoinByCodeClick: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onShareInvite: (ContractRecord) -> Unit,
    onEditDraft: (ContractRecord) -> Unit,
    onDeleteDraft: (ContractRecord) -> Unit
) {
    val palette = LocalAppPalette.current
    if (uiState.isLoading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = palette.primary)
        }
    } else if (!uiState.hasAnyContracts) {
        EmptyContractsCard(
            onNewContractClick = onNewContractClick,
            onJoinClick = onJoinByCodeClick
        )
    } else if (uiState.filteredContracts.isEmpty()) {
        NoResultsCard()
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            uiState.filteredContracts.forEach { contract ->
                ContractCard(
                    contract = contract,
                    currentUserId = currentUserId,
                    matchedOcrHint = uiState.contractMatchedOcrHint[contract.id],
                    onOpenDetail = { onOpenDetail(contract.id) },
                    onShareInvite = { onShareInvite(contract) },
                    onEditDraft = { onEditDraft(contract) },
                    onDeleteDraft = { onDeleteDraft(contract) }
                )
            }
        }
    }
}

@Composable
private fun EmptyContractsCard(
    onNewContractClick: () -> Unit,
    onJoinClick: () -> Unit
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_state"),
        shape = RoundedCornerShape(15.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, DashedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(38.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.empty_title),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = InkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.empty_subtitle),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    onClick = onNewContractClick,
                    modifier = Modifier.testTag("empty_state_cta")
                ) {
                    Text(
                        text = "＋ ${stringResource(R.string.empty_cta)}",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = palette.primary
                    )
                }
                TextButton(
                    onClick = onJoinClick,
                    modifier = Modifier.testTag("empty_state_join_cta")
                ) {
                    Text(
                        text = stringResource(R.string.join_contract_cta),
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun NoResultsCard() {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("no_results_state"),
        shape = RoundedCornerShape(15.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, DashedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.no_results_title),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = InkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.no_results_subtitle),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DisclaimerBanner() {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        color = palette.softSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF55584F),
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    ) {
                        append(stringResource(R.string.disclaimer_prefix))
                        append(" ")
                    }
                    withStyle(
                        SpanStyle(
                            color = InkMuted,
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    ) {
                        append(stringResource(R.string.disclaimer_body))
                    }
                }
            )
        }
    }
}

@Composable
private fun AppFooter(onOpenIdentityVerification: () -> Unit) {
    val palette = LocalAppPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = InkPrimary.copy(alpha = 0.07f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandLogo(markSize = 25.dp, fontSize = 16)
            Text(
                text = stringResource(R.string.footer_tagline),
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = Color(0xFF92958C)
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF92958C),
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp
                        )
                    ) {
                        append("صُنع بحُب ")
                    }
                    withStyle(
                        SpanStyle(
                            color = HeartCoral,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    ) {
                        append("♥")
                    }
                }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        TextButton(
            onClick = onOpenIdentityVerification,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(
                text = stringResource(R.string.identity_verify_nav),
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = palette.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun IncomingInvitesBanner(
    invites: List<InviteLookup>,
    isJoining: Boolean,
    onAcceptInvite: (InviteLookup) -> Unit
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.primaryTint,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("incoming_invites_banner")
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
                    imageVector = Icons.Rounded.MarkEmailUnread,
                    contentDescription = null,
                    tint = palette.primaryDark,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "دعوات عقود واردة بانتظارك (${invites.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = palette.primaryDark
                )
            }

            invites.forEach { invite ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = invite.contractTitle,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = InkPrimary
                            )
                            Text(
                                text = "مرسلة من: ${invite.creatorName} · كود ${invite.inviteCode}",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onAcceptInvite(invite) },
                            enabled = !isJoining,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("accept_incoming_invite_${invite.inviteCode}")
                        ) {
                            Text(
                                text = "انضمام",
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedSpacesStrip(
    currentUserId: String,
    spaces: List<SharedSpace>,
    totalSpacesCount: Int,
    contracts: List<ContractRecord>,
    searchQuery: String,
    activeFilter: SharedSpaceFilter,
    selectedDate: String?,
    matchedContractHint: Map<String, String>,
    matchedDocumentHint: Map<String, String>,
    isSharedSpacesProtected: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelected: (SharedSpaceFilter) -> Unit,
    onDateSelected: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onOpenSharedSpace: (String) -> Unit
) {
    val palette = LocalAppPalette.current
    var showDatePicker by remember { mutableStateOf(false) }
    val dateBadgeFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("ar-EG")) }
    val hasActiveFilters = searchQuery.isNotBlank() || activeFilter != SharedSpaceFilter.ALL || !selectedDate.isNullOrBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "المساحات المشتركة بين الأطراف",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = InkPrimary
                )
                if (isSharedSpacesProtected) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "المساحات المشتركة محمية بالبصمة",
                        tint = palette.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = if (hasActiveFilters) {
                    "${spaces.size} من $totalSpacesCount مساحة"
                } else {
                    "$totalSpacesCount مساحة"
                },
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted,
                modifier = Modifier.testTag("spaces_count_label")
            )
        }

        // Search bar for Shared Spaces (collaborator name, contract name, scanned document text, invite code, or date)
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    text = "ابحث باسم الشريك أو العقد أو نص المستند الممسوح...",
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
                    contentDescription = "بحث في المساحات المشتركة",
                    tint = palette.primary,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchChange("") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("spaces_search_clear_button")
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
                .testTag("spaces_search_input")
        )

        // Filter chips + Date Picker filter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SharedSpaceFilter.entries.forEach { itemFilter ->
                val selected = itemFilter == activeFilter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterSelected(itemFilter) },
                    label = {
                        Text(
                            text = itemFilter.label,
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
                        .testTag("spaces_filter_${itemFilter.name.lowercase()}")
                )
            }

            val dateSelected = !selectedDate.isNullOrBlank()
            FilterChip(
                selected = dateSelected,
                onClick = { showDatePicker = true },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DateRange,
                        contentDescription = null,
                        tint = if (dateSelected) palette.primaryDark else palette.primary,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    val formatted = selectedDate?.let { AgreementFormatters.formatDate(it).ifBlank { it } }
                    Text(
                        text = formatted ?: "تصفية بالتاريخ",
                        fontFamily = TajawalFontFamily,
                        fontWeight = if (dateSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    )
                },
                trailingIcon = if (dateSelected) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إلغاء تاريخ التصفية",
                            tint = palette.primaryDark,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onDateSelected(null) }
                                .testTag("spaces_clear_date_button")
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
                    .testTag("spaces_date_picker_chip")
            )
        }

        if (spaces.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, DashedBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "لا توجد مساحات أو عقود مطابقة لمعايير البحث والتصفية الحالية.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 13.sp,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                    TextButton(
                        onClick = onClearFilters,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("spaces_clear_filters_button")
                    ) {
                        Text(
                            text = "مسح الفلاتر وعرض كل المساحات",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = palette.primaryDark
                        )
                    }
                }
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(spaces, key = { it.id }) { space ->
                    val partnerUid = space.partnerUidFor(currentUserId)
                    val sharedCount = contracts.count { c ->
                        c.spaceId == space.id ||
                            (partnerUid != null && c.memberUids.size == 2 && c.memberUids.contains(partnerUid))
                    }
                    val lastDateLabel = (space.updatedAt?.toDate() ?: space.createdAt?.toDate())?.let {
                        dateBadgeFmt.format(it)
                    }
                    val matchedHint = matchedContractHint[space.id]
                    val matchedDocHint = matchedDocumentHint[space.id]

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surface.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .width(264.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenSharedSpace(space.id) }
                            .testTag("shared_space_card_${space.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.primaryTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Groups,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = space.title.ifBlank { "مساحة مشتركة" },
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$sharedCount عقود · ${space.paymentMemoCount} مذكرات · ${space.documentCount} مستندات",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp,
                                        color = palette.primaryDark,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSharedSpacesProtected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fingerprint,
                                        contentDescription = "محمية بالبصمة",
                                        tint = palette.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (!matchedDocHint.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.secondaryTint,
                                    modifier = Modifier.testTag("space_doc_match_hint_${space.id}")
                                ) {
                                    Text(
                                        text = "مستنده مطابق: $matchedDocHint",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = palette.secondaryFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            } else if (!matchedHint.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = palette.primaryTint
                                ) {
                                    Text(
                                        text = "عقد مطابق: $matchedHint",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = palette.primaryDark,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            } else if (!space.lastContractTitle.isNullOrBlank()) {
                                Text(
                                    text = "آخر عقد: ${space.lastContractTitle}",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!lastDateLabel.isNullOrBlank()) {
                                Text(
                                    text = "آخر نشاط: $lastDateLabel",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 10.sp,
                                    color = InkSubtle,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val localDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onDateSelected(localDate.toString())
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("spaces_date_confirm_button")
                ) {
                    Text(
                        text = "تطبيق",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryDark
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.testTag("spaces_date_cancel_button")
                ) {
                    Text(
                        text = "إلغاء",
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

private fun shareInvite(context: android.content.Context, contract: ContractRecord) {
    val text = AgreementFormatters.buildInviteShareText(contract)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
}
