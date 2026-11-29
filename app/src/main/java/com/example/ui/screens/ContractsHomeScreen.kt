package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ContractRecord
import com.example.data.SharedSpace
import com.example.ui.ContractFilter
import com.example.ui.ContractsHomeUiState
import com.example.ui.ContractsViewModel
import com.example.ui.components.BrandLogo
import com.example.ui.components.ContractCard
import com.example.ui.components.ContractFormContent
import com.example.ui.components.HeroSection
import com.example.ui.components.JoinContractDialog
import com.example.ui.components.StatsRow
import com.example.ui.components.TopBar
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DashedBorder
import com.example.ui.theme.FilterTrackBg
import com.example.ui.theme.GreenDark
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.GreenTintBadge
import com.example.ui.theme.HeartCoral
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.ToastDarkBg
import com.example.util.AgreementFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractsHomeScreen(
    currentUserId: String,
    uiState: ContractsHomeUiState,
    viewModel: ContractsViewModel,
    remindersEnabled: Boolean,
    onRequestReminders: () -> Unit,
    onOpenContractDetail: (String) -> Unit,
    onOpenSharedSpace: (String) -> Unit,
    onOpenIdentityVerification: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableWidth = maxWidth
        val isTwoPane = availableWidth >= 820.dp
        val isCompact = availableWidth < 600.dp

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
            floatingActionButton = {
                if (!isTwoPane) {
                    FloatingActionButton(
                        onClick = { viewModel.openNewForm(openSheet = true) },
                        containerColor = GreenPrimary,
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
                            onReminderClick = onRequestReminders,
                            onIdentityVerificationClick = onOpenIdentityVerification,
                            onSignOutClick = onSignOut
                        )
                    }

                    item {
                        HeroSection(
                            onNewAgreementClick = {
                                viewModel.openNewForm(openSheet = !isTwoPane)
                            }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::openJoinDialog,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("join_by_code_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = GreenPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.join_contract_cta),
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = GreenPrimary
                                )
                            }

                            OutlinedButton(
                                onClick = onOpenIdentityVerification,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (uiState.userProfile?.phoneVerified == true) {
                                        GreenPrimary.copy(alpha = 0.45f)
                                    } else {
                                        BorderLine
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("hero_verify_identity_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.userProfile?.phoneVerified == true) {
                                        Icons.Rounded.PhoneAndroid
                                    } else {
                                        Icons.Rounded.VerifiedUser
                                    },
                                    contentDescription = null,
                                    tint = if (uiState.userProfile?.phoneVerified == true) {
                                        GreenPrimary
                                    } else {
                                        InkMuted
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.userProfile?.phoneVerified == true) {
                                        "الهاتف موثّق · الهوية"
                                    } else {
                                        stringResource(R.string.identity_verify_nav)
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (uiState.userProfile?.phoneVerified == true) {
                                        GreenDark
                                    } else {
                                        InkPrimary
                                    }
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

                    if (uiState.spaces.isNotEmpty()) {
                        item {
                            SharedSpacesStrip(
                                currentUserId = currentUserId,
                                spaces = uiState.spaces,
                                contracts = uiState.allContracts,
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
                                        compact = false,
                                        onSearchChange = viewModel::onSearchQueryChange,
                                        onFilterSelected = viewModel::onFilterSelected
                                    )

                                    ContractsListSection(
                                        currentUserId = currentUserId,
                                        uiState = uiState,
                                        onNewContractClick = { viewModel.openNewForm(openSheet = false) },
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
                                    color = CardWhite,
                                    border = BorderStroke(1.dp, CardBorder),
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
                                        onRequirePhoneChange = viewModel::updateFormRequirePhone,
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
                                compact = isCompact,
                                onSearchChange = viewModel::onSearchQueryChange,
                                onFilterSelected = viewModel::onFilterSelected
                            )
                        }

                        if (uiState.isLoading) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = GreenPrimary)
                                }
                            }
                        } else if (!uiState.loadError.isNullOrBlank()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = CardWhite,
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
                                    onNewContractClick = { viewModel.openNewForm(openSheet = true) },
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
                                    onOpenDetail = { onOpenContractDetail(contract.id) },
                                    onShareInvite = { shareInvite(context, contract) },
                                    onEditDraft = { viewModel.openEditForm(contract, openSheet = true) },
                                    onDeleteDraft = { viewModel.requestDeleteDraft(contract) }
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
                containerColor = CardWhite,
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
                    onRequirePhoneChange = viewModel::updateFormRequirePhone,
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

    if (uiState.isJoinDialogOpen) {
        JoinContractDialog(
            inviteCode = uiState.joinCodeInput,
            errorMessage = uiState.joinError,
            isJoining = uiState.isJoining,
            onCodeChange = viewModel::updateJoinCode,
            onConfirm = { viewModel.submitJoinByCode(onJoined = onOpenContractDetail) },
            onDismiss = viewModel::dismissJoinDialog
        )
    }

    uiState.pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDraft,
            containerColor = CardWhite,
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
    compact: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelected: (ContractFilter) -> Unit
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
    }
}

@Composable
private fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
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
            focusedContainerColor = CardWhite,
            unfocusedContainerColor = CardWhite,
            focusedBorderColor = Color(0xFF9BB38C),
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
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(FilterTrackBg)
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
                    .background(if (selected) CardWhite else Color.Transparent)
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
                    color = if (selected) InkPrimary else InkMuted,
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
    if (uiState.isLoading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = GreenPrimary)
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_state"),
        shape = RoundedCornerShape(15.dp),
        color = CardWhite,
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
                tint = GreenPrimary,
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
                        color = GreenPrimary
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("no_results_state"),
        shape = RoundedCornerShape(15.dp),
        color = CardWhite,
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        color = SoftSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = Color(0xFF8A9B71),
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
                color = GreenPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SharedSpacesStrip(
    currentUserId: String,
    spaces: List<SharedSpace>,
    contracts: List<ContractRecord>,
    onOpenSharedSpace: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "المساحات المشتركة بين الأطراف",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = InkPrimary
            )
            Text(
                text = "${spaces.size} مساحة",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted
            )
        }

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
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .width(248.dp)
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
                                    .background(GreenTintBadge),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = GreenPrimary,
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
                                    maxLines = 1
                                )
                                Text(
                                    text = "$sharedCount عقود مشتركة",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = GreenDark,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (!space.lastContractTitle.isNullOrBlank()) {
                            Text(
                                text = "آخر عقد: ${space.lastContractTitle}",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = InkMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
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
